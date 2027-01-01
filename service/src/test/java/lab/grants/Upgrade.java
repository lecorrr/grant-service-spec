package lab.grants;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Map;

/** A database that an older version has left behind, and this version at work on it. */
record Upgrade(String database, OwnService service) implements AutoCloseable {
    static Upgrade from(String version) throws SQLException {
        String database = FullService.databaseOfVersion(version);
        FullService.migrate(database, FullService.OBSERVER_PASSWORD);
        return new Upgrade(database, OwnService.start(database, Map.of()));
    }

    Applicant applicant(String associationCode) {
        return Applicant.of(service, associationCode);
    }

    /** How many applications go by the model of an older version. */
    int leftBehind() throws SQLException {
        try (Connection superuser = FullService.superuser(database);
                Statement statement = superuser.createStatement();
                ResultSet rows = statement.executeQuery("""
                        select count(distinct e.proc_inst_id_)
                        from act_ru_execution e
                        join act_re_procdef d on d.id_ = e.proc_def_id_
                        where d.version_ < (select max(version_) from act_re_procdef where key_ = d.key_)""")) {
            rows.next();
            return rows.getInt(1);
        }
    }

    @Override
    public void close() {
        service.close();
    }
}
