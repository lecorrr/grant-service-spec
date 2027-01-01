package lab.grants.cases;

import static java.util.stream.Collectors.toMap;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lab.grants.cases.BuildingReply.Found;
import lab.grants.cases.BuildingReply.NotFound;
import lab.grants.cases.BuildingReply.Unavailable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class BuildingCheckStore {
    private final JdbcClient db;

    BuildingCheckStore(JdbcClient db) {
        this.db = db;
    }

    void begin(BuildingChecks.Check check, Instant at) {
        db.sql("""
                        insert into building_checks (id, application_id, version, building, asked_at)
                        values (:id, :application, :version, :building, :at)""")
                .param("id", check.id())
                .param("application", check.applicationId())
                .param("version", check.version())
                .param("building", check.building().position())
                .param("at", Rows.at(at))
                .update();
    }

    void finish(UUID id, Instant at, BuildingReply reply) {
        switch (reply) {
            case Found found ->
                db.sql("""
                                update building_checks set finished_at = :at, outcome = 'FOUND', status = :status,
                                    address = :address, floors = :floors
                                where id = :id""")
                        .param("at", Rows.at(at))
                        .param("status", found.status().name())
                        .param("address", found.address())
                        .param("floors", found.floors())
                        .param("id", id)
                        .update();
            case NotFound notFound ->
                db.sql("update building_checks set finished_at = :at, outcome = 'NOT_FOUND' where id = :id")
                        .param("at", Rows.at(at))
                        .param("id", id)
                        .update();
            case Unavailable unavailable ->
                db.sql("""
                                update building_checks set finished_at = :at, outcome = 'UNAVAILABLE', failure = :why
                                where id = :id""")
                        .param("at", Rows.at(at))
                        .param("why", unavailable.why())
                        .param("id", id)
                        .update();
        }
    }

    /**
     * The buildings that the register has said nothing about. One that it keeps silent about must not hold up the others,
     * so the one with the fewest failures comes first.
     */
    List<BuildingChecks.Unanswered> unanswered(UUID applicationId, int version) {
        return db.sql("""
                        select b.position, b.identifier
                        from application_buildings b
                        left join building_checks c on c.application_id = b.application_id and c.version = b.version
                            and c.building = b.position
                        where b.application_id = :application and b.version = :version and b.identifier is not null
                        group by b.position, b.identifier
                        having count(*) filter (where c.outcome in ('FOUND', 'NOT_FOUND')) = 0
                        order by count(*) filter (where c.outcome = 'UNAVAILABLE'), b.position""")
                .param("application", applicationId)
                .param("version", version)
                .query((row, index) ->
                        new BuildingChecks.Unanswered(row.getInt("position"), row.getString("identifier")))
                .list();
    }

    /** How often the register gave no answer about this version of the application. */
    int failuresOf(BuildingChecks.Check check) {
        return db.sql("""
                        select count(*) from building_checks
                        where application_id = :application and version = :version and outcome = 'UNAVAILABLE'""")
                .param("application", check.applicationId())
                .param("version", check.version())
                .query(Integer.class)
                .single();
    }

    /** By the place of the building. The answer about an earlier version may be about another building. */
    Map<Integer, BuildingAnswer> answers(UUID applicationId, int version) {
        return db
                .sql("""
                        select distinct on (building) building, finished_at, outcome, status, address, floors
                        from building_checks
                        where application_id = :application and version = :version and outcome in ('FOUND', 'NOT_FOUND')
                        order by building, asked_at desc""")
                .param("application", applicationId)
                .param("version", version)
                .query((row, index) -> Map.entry(
                        row.getInt("building"), new BuildingAnswer(Rows.instant(row, "finished_at"), reply(row))))
                .stream()
                .collect(toMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    private static BuildingReply.Answer reply(ResultSet row) throws SQLException {
        if (row.getString("outcome").equals("NOT_FOUND")) {
            return new NotFound();
        }
        return new Found(
                BuildingReply.Status.valueOf(row.getString("status")),
                row.getString("address"),
                row.getObject("floors", Integer.class));
    }
}
