package lab.grants.cases;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lab.grants.cases.Decision.FundedBuilding;
import lab.grants.cases.Decision.Grant;
import lab.grants.cases.Review.Ground;
import lab.grants.cases.Review.GroundCode;
import lab.grants.rules.Money;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class DecisionStore {
    private static final String FUNDED = """
            select a.number, f.identifier, b.address, f.amount_kopecks
            from funded_buildings f
            join applications a on a.id = f.application_id
            join application_buildings b
                on b.application_id = f.application_id and b.version = f.version and b.position = f.building
            """;

    private final JdbcClient db;

    DecisionStore(JdbcClient db) {
        this.db = db;
    }

    /** Without the buildings of an approval. */
    void add(UUID applicationId, Decision decision, Review.Entry review, Staff head) {
        db.sql("""
                        insert into decisions (application_id, number, decided_on, outcome, review_id, reviewer,
                                               confirmed_by, confirmed_by_name)
                        values (:application, :number, :on, :outcome, :review, :reviewer, :head, :headName)""")
                .param("application", applicationId)
                .param("number", decision.number())
                .param("on", decision.decidedOn())
                .param("outcome", decision instanceof Decision.Approved ? "APPROVED" : "REFUSED")
                .param("review", review.id())
                .param("reviewer", review.reviewer().login())
                .param("head", head.login())
                .param("headName", head.name())
                .update();
    }

    /**
     * Gives money to one building. Nothing is written, and the answer is false, if it got money before.
     *
     * @param place of the building in that version of the application, from one on
     */
    boolean fund(UUID applicationId, int version, int place, FundedBuilding building) {
        int written = db.sql("""
                        insert into funded_buildings (application_id, version, building, identifier, amount_kopecks)
                        values (:application, :version, :place, :identifier, :amount)
                        on conflict on constraint funded_buildings_only_once do nothing""")
                .param("application", applicationId)
                .param("version", version)
                .param("place", place)
                .param("identifier", building.identifier())
                .param("amount", building.amount().kopecks())
                .update();
        return written == 1;
    }

    /** The number of the application that this building got its money by. */
    Optional<String> fundedBy(String identifier) {
        return db.sql("""
                        select a.number from funded_buildings f join applications a on a.id = f.application_id
                        where f.identifier = :identifier""").param("identifier", identifier).query(String.class).optional();
    }

    /** Every building that this association got money for, the oldest first. */
    List<Grant> grantsOf(String associationCode) {
        return db.sql(FUNDED + "where a.association_code = :code order by a.id, f.building")
                .param("code", associationCode)
                .query((row, index) -> new Grant(row.getString("number"), funded(row)))
                .list();
    }

    private static FundedBuilding funded(ResultSet row) throws SQLException {
        return new FundedBuilding(
                row.getString("identifier"), row.getString("address"), new Money(row.getLong("amount_kopecks")));
    }

    Optional<Decision> find(UUID applicationId) {
        List<FundedBuilding> buildings = db.sql(FUNDED + "where a.id = :application order by f.building")
                .param("application", applicationId)
                .query((row, index) -> funded(row))
                .list();
        return db.sql("""
                        select d.number, d.decided_on, d.outcome, r.ground_code, r.ground_text
                        from decisions d join reviews r on r.id = d.review_id where d.application_id = :application""")
                .param("application", applicationId)
                .<Decision>query((row, index) -> row.getString("outcome").equals("APPROVED")
                        ? new Decision.Approved(row.getString("number"), Rows.day(row, "decided_on"), buildings)
                        : new Decision.Refused(
                                row.getString("number"),
                                Rows.day(row, "decided_on"),
                                new Ground(
                                        GroundCode.valueOf(row.getString("ground_code")),
                                        row.getString("ground_text"))))
                .optional();
    }
}
