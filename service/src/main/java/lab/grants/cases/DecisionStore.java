package lab.grants.cases;

import java.util.Optional;
import java.util.UUID;
import lab.grants.cases.Review.Ground;
import lab.grants.cases.Review.GroundCode;
import lab.grants.rules.Money;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class DecisionStore {
    private final JdbcClient db;

    DecisionStore(JdbcClient db) {
        this.db = db;
    }

    void add(UUID applicationId, Decision decision, Review.Entry review, Staff head) {
        db.sql("""
                        insert into decisions (application_id, number, decided_on, outcome, amount_kopecks,
                                               review_id, reviewer, confirmed_by, confirmed_by_name)
                        values (:application, :number, :on, :outcome, :amount, :review, :reviewer, :head, :headName)""")
                .param("application", applicationId)
                .param("number", decision.number())
                .param("on", decision.decidedOn())
                .param("outcome", decision instanceof Decision.Approved ? "APPROVED" : "REFUSED")
                .param(
                        "amount",
                        decision instanceof Decision.Approved approved
                                ? approved.amount().kopecks()
                                : null)
                .param("review", review.id())
                .param("reviewer", review.reviewer().login())
                .param("head", head.login())
                .param("headName", head.name())
                .update();
    }

    Optional<Decision> find(UUID applicationId) {
        return db.sql("""
                        select d.number, d.decided_on, d.outcome, d.amount_kopecks, r.ground_code, r.ground_text
                        from decisions d join reviews r on r.id = d.review_id where d.application_id = :application""")
                .param("application", applicationId)
                .<Decision>query((row, index) -> row.getString("outcome").equals("APPROVED")
                        ? new Decision.Approved(
                                row.getString("number"),
                                Rows.day(row, "decided_on"),
                                new Money(row.getLong("amount_kopecks")))
                        : new Decision.Refused(
                                row.getString("number"),
                                Rows.day(row, "decided_on"),
                                new Ground(
                                        GroundCode.valueOf(row.getString("ground_code")),
                                        row.getString("ground_text"))))
                .optional();
    }
}
