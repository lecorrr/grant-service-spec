package lab.grants.cases;

import java.time.Duration;
import java.time.InstantSource;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** The outbox: {@link CaseLog} puts letters in, and here is what whoever carries them away needs. */
@Repository
public class Letters {
    /** A broker that has lost its queues tells nobody. After this time a letter is handed over once more. */
    private static final Duration PATIENCE = Duration.ofHours(1);

    private final JdbcClient db;
    private final InstantSource clock;

    Letters(JdbcClient db, InstantSource clock) {
        this.db = db;
        this.clock = clock;
    }

    public List<Letter> toHandOver(int limit) {
        return db.sql("""
                        select l.id, m.sent_at, v.email, l.subject, m.text
                        from letters l
                        join messages m on m.id = l.message_id
                        join application_versions v on v.application_id = l.application_id and v.version = l.version
                        where l.finished_at is null and (l.handed_over_at is null or l.handed_over_at <= :before)
                        order by l.id
                        limit :limit""")
                .param("before", Rows.at(clock.instant().minus(PATIENCE)))
                .param("limit", limit)
                .query((row, index) -> new Letter(
                        row.getObject("id", UUID.class),
                        Rows.instant(row, "sent_at"),
                        row.getString("email"),
                        row.getString("subject"),
                        row.getString("text")))
                .list();
    }

    public void handedOver(UUID id) {
        db.sql("update letters set handed_over_at = :now where id = :id")
                .param("now", Rows.at(clock.instant()))
                .param("id", id)
                .update();
    }

    /**
     * The news may come twice, and the first one stays. False if there is no such letter. No letter ends in the future,
     * even if the other machine's clock is fast: whatever waits behind it would not be noticed until then.
     */
    public boolean finish(UUID id, Letter.End end) {
        int changed = db.sql("""
                        update letters set finished_at = least(:at, :now), outcome = :outcome, reason = :reason
                        where id = :id and finished_at is null""")
                .param("at", Rows.at(end.at()))
                .param("now", Rows.at(clock.instant()))
                .param("outcome", end.outcome().name())
                .param("reason", end.reason())
                .param("id", id)
                .update();
        return changed == 1
                || db.sql("select exists (select from letters where id = :id)")
                        .param("id", id)
                        .query(Boolean.class)
                        .single();
    }
}
