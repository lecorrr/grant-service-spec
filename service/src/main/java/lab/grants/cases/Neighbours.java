package lab.grants.cases;

import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Whether the neighbours answer, by what the cases have heard from them. Nobody is asked only to find out: a question to
 * a state register is about somebody and needs a reason.
 */
@Repository
public class Neighbours {
    /** An application that waits for a register asks every 15 minutes. An older failure says nothing about today. */
    private static final Duration ASKED_LATELY = Duration.ofMinutes(30);

    /** A letter arrives within seconds. */
    private static final Duration LATE = Duration.ofMinutes(15);

    /** After three days the letters service gives a letter up and says so. */
    private static final Duration LOST = Duration.ofDays(4);

    /** The latest one, and since when there has been nothing else. A check of ЄДР is two questions: half an answer is none. */
    private static final String FAILURE_OF_EDR = """
            with answered as (
                select coalesce(max(started_at), '-infinity') as at
                from registry_checks where outcome in ('FOUND', 'NOT_FOUND'))
            select r.id, r.failure, r.asked_at,
                (select min(started_at) from registry_checks
                where outcome = 'UNAVAILABLE' and started_at > answered.at) as since
            from answered
            join registry_checks c on c.outcome = 'UNAVAILABLE' and c.started_at > answered.at
            join registry_requests r on r.check_id = c.id and r.failure is not null
            order by c.started_at desc limit 1""";

    private static final String ANSWER_OF_EDR = """
            select finished_at from registry_checks where outcome in ('FOUND', 'NOT_FOUND')
            order by started_at desc limit 1""";

    private static final String FAILURE_OF_BUILDINGS = """
            with answered as (
                select coalesce(max(asked_at), '-infinity') as at
                from building_checks where outcome in ('FOUND', 'NOT_FOUND'))
            select c.id, c.failure, c.asked_at,
                (select min(asked_at) from building_checks
                where outcome = 'UNAVAILABLE' and asked_at > answered.at) as since
            from answered
            join building_checks c on c.outcome = 'UNAVAILABLE' and c.asked_at > answered.at
            order by c.asked_at desc limit 1""";

    private static final String ANSWER_OF_BUILDINGS = """
            select finished_at from building_checks where outcome in ('FOUND', 'NOT_FOUND')
            order by asked_at desc limit 1""";

    /**
     * One full mailbox keeps its letter waiting for days while the others arrive. So a letter is late only if no other
     * has ended since it was written, or if it has waited longer than anybody would try.
     */
    private static final String LATE_LETTER = """
            select l.id, m.sent_at, l.handed_over_at is null as still_here
            from letters l join messages m on m.id = l.message_id
            where l.finished_at is null and (m.sent_at <= :lost or (m.sent_at <= :late
                and m.sent_at > coalesce((select max(finished_at) from letters), '-infinity')))
            order by l.id limit 1""";

    private record Failure(Contact.Silent silence, Instant askedAt) {}

    private final JdbcClient db;
    private final InstantSource clock;

    Neighbours(JdbcClient db, InstantSource clock) {
        this.db = db;
        this.clock = clock;
    }

    public Contact edr() {
        return register(FAILURE_OF_EDR, ANSWER_OF_EDR);
    }

    public Contact buildings() {
        return register(FAILURE_OF_BUILDINGS, ANSWER_OF_BUILDINGS);
    }

    public Contact letters() {
        Optional<Contact.Silent> late = db.sql(LATE_LETTER)
                .param("late", Rows.at(clock.instant().minus(LATE)))
                .param("lost", Rows.at(clock.instant().minus(LOST)))
                .query((row, index) -> new Contact.Silent(
                        Rows.instant(row, "sent_at"),
                        row.getObject("id", UUID.class),
                        row.getBoolean("still_here") ? "the broker has not taken it" : "no word of how it ended"))
                .optional();
        return late.isPresent() ? late.get() : answered("select max(finished_at) from letters");
    }

    private Contact register(String lastFailure, String lastAnswer) {
        Optional<Failure> failure = db.sql(lastFailure)
                .query((row, index) -> new Failure(
                        new Contact.Silent(
                                Rows.instant(row, "since"), row.getObject("id", UUID.class), row.getString("failure")),
                        Rows.instant(row, "asked_at")))
                .optional();
        if (failure.isEmpty()) {
            return answered(lastAnswer);
        }
        boolean lately = failure.get().askedAt().isAfter(clock.instant().minus(ASKED_LATELY));
        return lately ? failure.get().silence() : new Contact.Unknown();
    }

    private Contact answered(String lastAnswer) {
        return db.sql(lastAnswer)
                .query(OffsetDateTime.class)
                .optional()
                .<Contact>map(last -> new Contact.Answers(last.toInstant()))
                .orElseGet(Contact.Unknown::new);
    }
}
