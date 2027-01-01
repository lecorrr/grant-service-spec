package lab.grants.cases;

import static java.util.stream.Collectors.groupingBy;
import static java.util.stream.Collectors.mapping;
import static java.util.stream.Collectors.toList;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import lab.grants.cases.Review.Defect;
import lab.grants.cases.Review.DefectCode;
import lab.grants.cases.Review.Ground;
import lab.grants.cases.Review.GroundCode;
import lab.grants.rules.Kyiv;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Reviews with what followed from them: time to correct, or a chance to explain. */
@Repository
class ReviewStore {
    record Suspension(long reviewId, LocalDate suspendedOn, LocalDate correctBy) {}

    /** A suspension that ended with a correction. */
    record Pause(LocalDate suspendedOn, LocalDate correctedOn) {
        long days() {
            return ChronoUnit.DAYS.between(suspendedOn, correctedOn);
        }
    }

    /** The applicant is invited in the moment of the review. */
    record Hearing(
            long reviewId,
            LocalDate invitedOn,
            LocalDate explainBy,
            @Nullable String explanation) {}

    /**
     * A defect that the applicant has been told about.
     *
     * @param building named by its identifier, if at all
     * @param address where the building stood then
     */
    record Told(
            DefectCode code,
            @Nullable String building,
            @Nullable String address) {}

    private record DefectRow(long reviewId, Defect defect) {}

    private final JdbcClient db;

    ReviewStore(JdbcClient db) {
        this.db = db;
    }

    void add(UUID applicationId, Instant at, Staff reviewer, Review review, @Nullable String comment) {
        Ground ground = review instanceof Review.Refuse refuse ? refuse.ground() : null;
        long id = db.sql("""
                        insert into reviews
                            (application_id, reviewed_at, reviewer, reviewer_name, outcome, ground_code, ground_text, comment)
                        values (:application, :at, :login, :name, :outcome, :groundCode, :groundText, :comment)
                        returning id""")
                .param("application", applicationId)
                .param("at", Rows.at(at))
                .param("login", reviewer.login())
                .param("name", reviewer.name())
                .param("outcome", review.outcome().name())
                .param("groundCode", ground == null ? null : ground.code().name())
                .param("groundText", ground == null ? null : ground.text())
                .param("comment", comment)
                .query(Long.class)
                .single();
        if (review instanceof Review.Suspend suspend) {
            int position = 0;
            for (Defect defect : suspend.defects()) {
                position++;
                insert(id, position, defect);
            }
        }
    }

    /** The newest first. */
    List<Review.Entry> all(UUID applicationId) {
        Map<Long, List<Defect>> defects = db
                .sql("""
                        select d.review_id, d.code, d.building, d.what, d.requirement, d.how_to_fix
                        from defects d join reviews r on r.id = d.review_id
                        where r.application_id = :application order by d.review_id, d.position""")
                .param("application", applicationId)
                .query((row, index) -> new DefectRow(
                        row.getLong("review_id"),
                        new Defect(
                                DefectCode.valueOf(row.getString("code")),
                                row.getString("building"),
                                row.getString("what"),
                                row.getString("requirement"),
                                row.getString("how_to_fix"))))
                .list()
                .stream()
                .collect(groupingBy(DefectRow::reviewId, mapping(DefectRow::defect, toList())));
        return db.sql("""
                        select id, reviewed_at, reviewer, reviewer_name, outcome, ground_code, ground_text, comment
                        from reviews where application_id = :application order by id desc""")
                .param("application", applicationId)
                .query((row, index) -> entry(row, defects))
                .list();
    }

    Review.Entry latest(UUID applicationId) {
        return all(applicationId).getFirst();
    }

    List<Told> toldBefore(UUID applicationId) {
        return db.sql("""
                        select distinct d.code, d.building, b.address
                        from defects d
                        join reviews r on r.id = d.review_id
                        left join application_buildings b
                            on b.application_id = r.application_id and b.identifier = d.building
                        where r.application_id = :application""")
                .param("application", applicationId)
                .query((row, index) -> new Told(
                        DefectCode.valueOf(row.getString("code")), row.getString("building"), row.getString("address")))
                .list();
    }

    boolean wasReviewedBy(UUID applicationId, String login) {
        return db.sql("select exists (select from reviews where application_id = :application and reviewer = :login)")
                .param("application", applicationId)
                .param("login", login)
                .query(Boolean.class)
                .single();
    }

    void suspend(long reviewId, LocalDate on, LocalDate correctBy) {
        db.sql("insert into suspensions (review_id, suspended_on, correct_by) values (:review, :on, :by)")
                .param("review", reviewId)
                .param("on", on)
                .param("by", correctBy)
                .update();
    }

    Optional<Suspension> latestSuspension(UUID applicationId) {
        return db.sql("""
                        select s.review_id, s.suspended_on, s.correct_by
                        from suspensions s join reviews r on r.id = s.review_id
                        where r.application_id = :application order by s.review_id desc limit 1""")
                .param("application", applicationId)
                .query((row, index) -> new Suspension(
                        row.getLong("review_id"), Rows.day(row, "suspended_on"), Rows.day(row, "correct_by")))
                .optional();
    }

    void correctBy(long reviewId, LocalDate day) {
        db.sql("update suspensions set correct_by = :day where review_id = :review")
                .param("day", day)
                .param("review", reviewId)
                .update();
    }

    /** Every correction is a new version, and nothing else is, so the first suspension ends with the second version. */
    List<Pause> pauses(UUID applicationId) {
        return db.sql("""
                        select s.suspended_on, v.submitted_at
                        from (
                            select s.suspended_on, row_number() over (order by s.review_id) as number
                            from suspensions s join reviews r on r.id = s.review_id
                            where r.application_id = :application) s
                        join application_versions v
                            on v.application_id = :application and v.version = s.number + 1""")
                .param("application", applicationId)
                .query((row, index) ->
                        new Pause(Rows.day(row, "suspended_on"), Kyiv.dayOf(Rows.instant(row, "submitted_at"))))
                .list();
    }

    void invite(long reviewId, LocalDate explainBy) {
        db.sql("insert into hearings (review_id, explain_by) values (:review, :by)")
                .param("review", reviewId)
                .param("by", explainBy)
                .update();
    }

    Optional<Hearing> latestHearing(UUID applicationId) {
        return db.sql("""
                        select h.review_id, r.reviewed_at, h.explain_by, h.explanation
                        from hearings h join reviews r on r.id = h.review_id
                        where r.application_id = :application order by h.review_id desc limit 1""")
                .param("application", applicationId)
                .query((row, index) -> new Hearing(
                        row.getLong("review_id"),
                        Kyiv.dayOf(Rows.instant(row, "reviewed_at")),
                        Rows.day(row, "explain_by"),
                        row.getString("explanation")))
                .optional();
    }

    void explainBy(long reviewId, LocalDate day) {
        db.sql("update hearings set explain_by = :day where review_id = :review")
                .param("day", day)
                .param("review", reviewId)
                .update();
    }

    boolean wasHeardAbout(UUID applicationId, GroundCode ground) {
        return db.sql("""
                        select exists (
                            select from hearings h join reviews r on r.id = h.review_id
                            where r.application_id = :application and r.ground_code = :ground)""")
                .param("application", applicationId)
                .param("ground", ground.name())
                .query(Boolean.class)
                .single();
    }

    void explain(long reviewId, Instant at, String explanation) {
        db.sql("update hearings set explained_at = :at, explanation = :text where review_id = :review")
                .param("at", Rows.at(at))
                .param("text", explanation)
                .param("review", reviewId)
                .update();
    }

    private void insert(long reviewId, int position, Defect defect) {
        db.sql("""
                        insert into defects (review_id, code, building, position, what, requirement, how_to_fix)
                        values (:review, :code, :building, :position, :what, :requirement, :howToFix)""")
                .param("review", reviewId)
                .param("code", defect.code().name())
                .param("building", defect.building())
                .param("position", position)
                .param("what", defect.what())
                .param("requirement", defect.requirement())
                .param("howToFix", defect.howToFix())
                .update();
    }

    private static Review.Entry entry(ResultSet row, Map<Long, List<Defect>> defects) throws SQLException {
        long id = row.getLong("id");
        Review review = switch (Review.Outcome.valueOf(row.getString("outcome"))) {
            case APPROVE -> new Review.Approve();
            case SUSPEND -> new Review.Suspend(defects.getOrDefault(id, List.of()));
            case REFUSE ->
                new Review.Refuse(
                        new Ground(GroundCode.valueOf(row.getString("ground_code")), row.getString("ground_text")));
        };
        return new Review.Entry(
                id,
                Rows.instant(row, "reviewed_at"),
                new Staff(row.getString("reviewer"), row.getString("reviewer_name")),
                review,
                row.getString("comment"));
    }
}
