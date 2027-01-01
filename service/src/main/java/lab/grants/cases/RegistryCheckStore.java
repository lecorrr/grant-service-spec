package lab.grants.cases;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lab.grants.cases.RegistryReply.Found;
import lab.grants.cases.RegistryReply.Head;
import lab.grants.cases.RegistryReply.NotFound;
import lab.grants.cases.RegistryReply.Unavailable;
import lab.grants.rules.Money;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class RegistryCheckStore {
    private record Answered(UUID checkId, Instant at, RegistryReply.Answer reply) {}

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

    UUID latest(UUID applicationId) {
        return db.sql("select id from registry_checks where application_id = :id order by id desc limit 1")
                .param("id", applicationId)
                .query(UUID.class)
                .single();
    }

    void addFindings(UUID checkId, List<Finding> findings) {
        for (Finding finding : findings) {
            db.sql("insert into registry_findings (check_id, code) values (:check, :code)")
                    .param("check", checkId)
                    .param("code", finding.name())
                    .update();
        }
    }

    void addCalculation(UUID checkId, Calculation calculation) {
        db.sql("""
                        insert into calculations (check_id, floors, floors_source, edition, price_kopecks,
                            share_percent, cap_kopecks, amount_kopecks)
                        values (:check, :floors, :source, :edition, :price, :share, :cap, :amount)""")
                .param("check", checkId)
                .param("floors", calculation.floors().number())
                .param("source", calculation.floors().source().name())
                .param("edition", calculation.edition())
                .param("price", calculation.price().kopecks())
                .param("share", calculation.sharePercent())
                .param("cap", calculation.cap().kopecks())
                .param("amount", calculation.amount().kopecks())
                .update();
    }

    Optional<RegistryAnswer> lastAnswer(UUID applicationId) {
        return db.sql("""
                        select id, finished_at, outcome, name, state, state_text, legal_form_code, legal_form_name
                        from registry_checks
                        where application_id = :id and outcome in ('FOUND', 'NOT_FOUND') order by id desc limit 1""")
                .param("id", applicationId)
                .query((row, index) -> new Answered(
                        row.getObject("id", UUID.class), Rows.instant(row, "finished_at"), withoutHeads(row)))
                .optional()
                .map(answered -> new RegistryAnswer(
                        answered.at(),
                        withHeads(answered),
                        findings(answered.checkId()),
                        calculation(answered.checkId()).orElse(null)));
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

    private static RegistryReply.Answer withoutHeads(ResultSet row) throws SQLException {
        if (row.getString("outcome").equals("NOT_FOUND")) {
            return new NotFound();
        }
        return new Found(
                row.getString("name"),
                row.getInt("state"),
                row.getString("state_text"),
                row.getString("legal_form_code"),
                row.getString("legal_form_name"),
                List.of());
    }

    private RegistryReply.Answer withHeads(Answered answered) {
        if (!(answered.reply() instanceof Found found)) {
            return answered.reply();
        }
        List<Head> heads = db.sql("""
                        select last_name, first_middle_name from registry_heads where check_id = :id order by position""")
                .param("id", answered.checkId())
                .query((row, index) -> new Head(row.getString("last_name"), row.getString("first_middle_name")))
                .list();
        return new Found(
                found.name(), found.state(), found.stateText(), found.legalFormCode(), found.legalFormName(), heads);
    }

    private List<Finding> findings(UUID checkId) {
        return db
                .sql("select code from registry_findings where check_id = :id")
                .param("id", checkId)
                .query((row, index) -> Finding.valueOf(row.getString("code")))
                .stream()
                .sorted()
                .toList();
    }

    private Optional<Calculation> calculation(UUID checkId) {
        return db.sql("""
                        select floors, floors_source, edition, price_kopecks, share_percent, cap_kopecks, amount_kopecks
                        from calculations where check_id = :id""")
                .param("id", checkId)
                .query((row, index) -> new Calculation(
                        new Calculation.Floors(
                                row.getInt("floors"), Calculation.Source.valueOf(row.getString("floors_source"))),
                        row.getObject("edition", LocalDate.class),
                        new Money(row.getLong("price_kopecks")),
                        row.getInt("share_percent"),
                        new Money(row.getLong("cap_kopecks")),
                        new Money(row.getLong("amount_kopecks"))))
                .optional();
    }
}
