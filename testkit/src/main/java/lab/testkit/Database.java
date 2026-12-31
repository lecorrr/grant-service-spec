package lab.testkit;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Map;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.MountableFile;

/** PostgreSQL with the users of the stand. */
public final class Database extends PostgreSQLContainer {
    public Database(Map<String, String> passwords) {
        super(System.getProperty("postgres.image"));
        withEnv(passwords);
        withCopyFileToContainer(
                MountableFile.forHostPath("../deploy/postgres/roles.sh"), "/docker-entrypoint-initdb.d/roles.sh");
    }

    /** As the services want it: with the port and without jdbc. */
    public String address(String name) {
        return getHost() + ":" + getMappedPort(5432) + "/" + name;
    }

    /** For whatever a service itself has no right to do. The schemas are searched in this order. */
    public Connection superuser(String address, String schemas) throws SQLException {
        return DriverManager.getConnection(
                "jdbc:postgresql://" + address + "?currentSchema=" + schemas, getUsername(), getPassword());
    }

    /** For a test that needs one to itself. */
    public String empty(String name, String owner) throws SQLException {
        try (Connection superuser = superuser(address("postgres"), "public");
                Statement statement = superuser.createStatement()) {
            statement.execute("create database " + name + " owner " + owner);
        }
        return address(name);
    }
}
