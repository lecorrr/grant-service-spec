package lab.grants.cases;

import java.util.Optional;
import java.util.UUID;
import lab.grants.cases.Review.Ground;
import lab.grants.cases.Review.GroundCode;
import lab.grants.rules.Money;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class DecisionStore {
    private final JdbcClient db;

    DecisionStore(JdbcClient db) {
        this.db = db;
    }

    /** Nothing is written, and the answer is false, if another decision gave money to the building before. */
    boolean add(
            UUID applicationId,
            Decision decision,
            @Nullable String buildingIdentifier,
            Review.Entry review,
            Staff head) {
        boolean approved = decision instanceof Decision.Approved;
        int written = db.sql("""
                        insert into decisions (application_id, number, decided_on, outcome, amount_kopecks,
                                               building_identifier, review_id, reviewer, confirmed_by, confirmed_by_name)
                        values (:application, :number, :on, :outcome, :amount, :building, :review, :reviewer, :head,
                                :headName)
                        on conflict on constraint decisions_one_payment_per_building do nothing""")
                .param("application", applicationId)
                .param("number", decision.number())
                .param("on", decision.decidedOn())
                .param("outcome", approved ? "APPROVED" : "REFUSED")
                .param(
                        "amount",
                        decision instanceof Decision.Approved approval
                                ? approval.amount().kopecks()
                                : null)
                .param("building", approved ? buildingIdentifier : null)
                .param("review", review.id())
                .param("reviewer", review.reviewer().login())
                .param("head", head.login())
                .param("headName", head.name())
                .update();
        return written == 1;
    }

    /** The number of the application that this building got its money by. */
    Optional<String> fundedBy(String buildingIdentifier) {
        return db.sql("""
                        select a.number from decisions d join applications a on a.id = d.application_id
                        where d.building_identifier = :building""")
                .param("building", buildingIdentifier)
                .query(String.class)
                .optional();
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
