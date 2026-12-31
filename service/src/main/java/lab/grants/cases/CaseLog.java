package lab.grants.cases;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** The history of a case, and the messages to its applicant with the letters that repeat them. */
@Repository
class CaseLog {
    private final JdbcClient db;

    CaseLog(JdbcClient db) {
        this.db = db;
    }

    void add(UUID applicationId, Instant at, String actor, String what) {
        add(applicationId, at, actor, what, null);
    }

    void add(UUID applicationId, Instant at, String actor, String what, @Nullable String comment) {
        db.sql("""
                        insert into history (application_id, happened_at, actor, what, comment)
                        values (:application, :at, :actor, :what, :comment)""")
                .param("application", applicationId)
                .param("at", Rows.at(at))
                .param("actor", actor)
                .param("what", what)
                .param("comment", comment)
                .update();
    }

    /** The letter goes to the address of the latest version. */
    void tell(UUID applicationId, Instant at, Notice notice) {
        db.sql("""
                        with message as (
                            insert into messages (application_id, sent_at, text, act_by)
                            values (:application, :at, :text, :actBy)
                            returning id, application_id)
                        insert into letters (message_id, application_id, version, subject)
                        select message.id, application_id, version, :subject
                        from message join application_versions using (application_id)
                        order by version desc limit 1""")
                .param("application", applicationId)
                .param("at", Rows.at(at))
                .param("text", notice.text())
                .param("actBy", notice.actBy())
                .param("subject", notice.subject())
                .update();
    }

    List<HistoryEvent> history(UUID applicationId) {
        return db.sql("select happened_at, actor, what, comment from history where application_id = :id order by id")
                .param("id", applicationId)
                .query((row, index) -> new HistoryEvent(
                        Rows.instant(row, "happened_at"),
                        row.getString("actor"),
                        row.getString("what"),
                        row.getString("comment")))
                .list();
    }

    List<Message> messages(UUID applicationId) {
        return db.sql("""
                        select m.sent_at, m.text, m.act_by, l.id, v.email, l.finished_at, l.outcome, l.reason
                        from messages m
                        left join letters l on l.message_id = m.id
                        left join application_versions v
                            on v.application_id = l.application_id and v.version = l.version
                        where m.application_id = :id
                        order by m.id desc""")
                .param("id", applicationId)
                .query((row, index) -> new Message(
                        Rows.instant(row, "sent_at"),
                        row.getString("text"),
                        Rows.dayOrNull(row, "act_by"),
                        letter(row)))
                .list();
    }

    private static Letter.@Nullable Delivery letter(ResultSet row) throws SQLException {
        UUID id = row.getObject("id", UUID.class);
        if (id == null) {
            return null;
        }
        String outcome = row.getString("outcome");
        Letter.End end = outcome == null
                ? null
                : new Letter.End(
                        Rows.instant(row, "finished_at"), Letter.Outcome.valueOf(outcome), row.getString("reason"));
        return new Letter.Delivery(id, row.getString("email"), end);
    }
}
