package lab.letters;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lab.letters.Events.LetterFinished;
import lab.letters.Events.LetterRequested;
import lab.letters.Events.Outcome;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class LetterStore {
    /** What the program that asked for a letter has not heard yet. */
    record News(String program, LetterFinished event) {}

    private final JdbcClient db;
    private final InstantSource clock;

    LetterStore(JdbcClient db, InstantSource clock) {
        this.db = db;
        this.clock = clock;
    }

    /** The same letter once more is no new letter. If it has ended already, its program is told again. */
    void receive(String program, LetterRequested request) {
        db.sql("""
                        insert into letters
                            (program, id, requested_at, received_at, next_attempt_at, recipient, subject, text)
                        values (:program, :id, :requestedAt, :now, :now, :to, :subject, :text)
                        on conflict (program, id) do update set reported_at = null
                        where letters.finished_at is not null""")
                .param("program", program)
                .param("id", request.letterId())
                .param("requestedAt", at(request.requestedAt()))
                .param("now", now())
                .param("to", request.to())
                .param("subject", request.subject())
                .param("text", request.text())
                .update();
    }

    /** The one that has waited longest. If nothing is heard of it for the given time, it can be taken again. */
    Optional<Letter> takeNext(Duration lease) {
        return db.sql("""
                        update letters set next_attempt_at = :until
                        where (program, id) = (
                            select program, id from letters
                            where finished_at is null and next_attempt_at <= :now
                            order by next_attempt_at
                            limit 1
                            for update skip locked)
                        returning program, id, received_at, recipient, subject, text, delays""")
                .param("until", at(clock.instant().plus(lease)))
                .param("now", now())
                .query((row, index) -> new Letter(
                        row.getString("program"),
                        row.getObject("id", UUID.class),
                        instant(row, "received_at"),
                        row.getString("recipient"),
                        row.getString("subject"),
                        row.getString("text"),
                        row.getInt("delays")))
                .optional();
    }

    void finish(Letter letter, Outcome outcome, @Nullable String reason) {
        db.sql("""
                        update letters
                        set finished_at = :now, next_attempt_at = null, outcome = :outcome, reason = :reason
                        where program = :program and id = :id and finished_at is null""")
                .param("now", now())
                .param("outcome", outcome.name())
                .param("reason", reason)
                .param("program", letter.program())
                .param("id", letter.id())
                .update();
    }

    void putOff(Letter letter, int delays, Duration pause, String reason) {
        db.sql("""
                        update letters set delays = :delays, next_attempt_at = :next, reason = :reason
                        where program = :program and id = :id and finished_at is null""")
                .param("delays", delays)
                .param("next", at(clock.instant().plus(pause)))
                .param("reason", reason)
                .param("program", letter.program())
                .param("id", letter.id())
                .update();
    }

    /**
     * Gives up all that came before the given time.
     *
     * @param reason for those that have none of their own yet
     */
    int giveUp(Instant receivedBefore, String reason) {
        return db.sql("""
                        update letters
                        set finished_at = :now, next_attempt_at = null, outcome = 'GIVEN_UP',
                            reason = coalesce(reason, :reason)
                        where finished_at is null and received_at < :before""")
                .param("now", now())
                .param("reason", reason)
                .param("before", at(receivedBefore))
                .update();
    }

    List<News> toReport(int limit) {
        return db.sql("""
                        select program, id, finished_at, outcome, reason from letters
                        where finished_at is not null and reported_at is null
                        order by finished_at
                        limit :limit""")
                .param("limit", limit)
                .query((row, index) -> new News(
                        row.getString("program"),
                        new LetterFinished(
                                row.getObject("id", UUID.class),
                                instant(row, "finished_at"),
                                Outcome.valueOf(row.getString("outcome")),
                                row.getString("reason"))))
                .list();
    }

    void reported(News news) {
        db.sql("update letters set reported_at = :now where program = :program and id = :id")
                .param("now", now())
                .param("program", news.program())
                .param("id", news.event().letterId())
                .update();
    }

    /** Leaves the numbers, the times and the outcomes. */
    int erase(Instant finishedBefore) {
        return db.sql("""
                        update letters
                        set recipient = null, subject = null, text = null, reason = null, erased_at = :now
                        where finished_at <= :before and erased_at is null""")
                .param("now", now())
                .param("before", at(finishedBefore))
                .update();
    }

    private OffsetDateTime now() {
        return at(clock.instant());
    }

    private static OffsetDateTime at(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }

    private static Instant instant(ResultSet row, String column) throws SQLException {
        return row.getObject(column, OffsetDateTime.class).toInstant();
    }
}
