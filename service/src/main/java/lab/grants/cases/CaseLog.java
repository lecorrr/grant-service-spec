package lab.grants.cases;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** The history of a case and the messages to its applicant. Both only grow. */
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

    void tell(UUID applicationId, Instant at, String text, @Nullable LocalDate actBy) {
        db.sql("""
                        insert into messages (application_id, sent_at, text, act_by)
                        values (:application, :at, :text, :actBy)""")
                .param("application", applicationId)
                .param("at", Rows.at(at))
                .param("text", text)
                .param("actBy", actBy)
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
        return db.sql("select sent_at, text, act_by from messages where application_id = :id order by id desc")
                .param("id", applicationId)
                .query((row, index) ->
                        new Message(Rows.instant(row, "sent_at"), row.getString("text"), Rows.dayOrNull(row, "act_by")))
                .list();
    }
}
