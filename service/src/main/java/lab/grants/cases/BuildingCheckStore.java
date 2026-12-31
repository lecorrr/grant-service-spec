package lab.grants.cases;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.Optional;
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
                        insert into building_checks (id, application_id, version, asked_at)
                        values (:id, :application, :version, :at)""")
                .param("id", check.id())
                .param("application", check.applicationId())
                .param("version", check.version())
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

    /** The answer about an earlier version may be about another building. */
    Optional<BuildingAnswer> answer(UUID applicationId, int version) {
        return db.sql("""
                        select finished_at, outcome, status, address, floors from building_checks
                        where application_id = :application and version = :version and outcome in ('FOUND', 'NOT_FOUND')
                        order by asked_at desc limit 1""")
                .param("application", applicationId)
                .param("version", version)
                .query((row, index) -> new BuildingAnswer(Rows.instant(row, "finished_at"), reply(row)))
                .optional();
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
