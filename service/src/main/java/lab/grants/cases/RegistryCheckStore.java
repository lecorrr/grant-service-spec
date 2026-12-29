package lab.grants.cases;

import java.time.Instant;
import java.util.UUID;
import lab.grants.cases.RegistryReply.Found;
import lab.grants.cases.RegistryReply.Head;
import lab.grants.cases.RegistryReply.NotFound;
import lab.grants.cases.RegistryReply.Unavailable;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class RegistryCheckStore {
    private final JdbcClient db;

    RegistryCheckStore(JdbcClient db) {
        this.db = db;
    }

    UUID begin(UUID applicationId, int version, Instant at) {
        return db.sql("""
                        insert into registry_checks (application_id, version, started_at)
                        values (:application, :version, :at) returning id""")
                .param("application", applicationId)
                .param("version", version)
                .param("at", Rows.at(at))
                .query(UUID.class)
                .single();
    }

    void asking(UUID messageId, UUID checkId, String operation, Instant at) {
        db.sql("""
                        insert into registry_requests (id, check_id, operation, asked_at)
                        values (:id, :check, :operation, :at)""")
                .param("id", messageId)
                .param("check", checkId)
                .param("operation", operation)
                .param("at", Rows.at(at))
                .update();
    }

    void asked(UUID messageId, Instant at, @Nullable String failure) {
        db.sql("update registry_requests set finished_at = :at, failure = :failure where id = :id")
                .param("at", Rows.at(at))
                .param("failure", failure)
                .param("id", messageId)
                .update();
    }

    void finish(UUID checkId, Instant at, RegistryReply reply) {
        switch (reply) {
            case Found found -> finishFound(checkId, at, found);
            case NotFound notFound -> finishEmpty(checkId, at, "NOT_FOUND");
            case Unavailable unavailable -> finishEmpty(checkId, at, "UNAVAILABLE");
        }
    }

    /** Whether the check before the latest one was answered, or there was none. */
    boolean wasAnsweredBefore(UUID applicationId, UUID checkId) {
        return db.sql("""
                        select outcome from registry_checks
                        where application_id = :application and id < :check order by id desc limit 1""")
                .param("application", applicationId)
                .param("check", checkId)
                .query((row, index) -> !"UNAVAILABLE".equals(row.getString("outcome")))
                .optional()
                .orElse(true);
    }

    private void finishEmpty(UUID checkId, Instant at, String outcome) {
        db.sql("update registry_checks set finished_at = :at, outcome = :outcome where id = :id")
                .param("at", Rows.at(at))
                .param("outcome", outcome)
                .param("id", checkId)
                .update();
    }

    private void finishFound(UUID checkId, Instant at, Found found) {
        db.sql("""
                        update registry_checks set finished_at = :at, outcome = 'FOUND', name = :name, state = :state,
                            state_text = :stateText, legal_form_code = :formCode, legal_form_name = :formName
                        where id = :id""")
                .param("at", Rows.at(at))
                .param("name", found.name())
                .param("state", found.state())
                .param("stateText", found.stateText())
                .param("formCode", found.legalFormCode())
                .param("formName", found.legalFormName())
                .param("id", checkId)
                .update();
        int position = 0;
        for (Head head : found.heads()) {
            position++;
            db.sql("""
                            insert into registry_heads (check_id, position, last_name, first_middle_name)
                            values (:check, :position, :lastName, :firstMiddleName)""")
                    .param("check", checkId)
                    .param("position", position)
                    .param("lastName", head.lastName())
                    .param("firstMiddleName", head.firstMiddleName())
                    .update();
        }
    }
}
