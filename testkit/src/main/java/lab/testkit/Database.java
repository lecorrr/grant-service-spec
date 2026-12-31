package lab.testkit;

import com.github.dockerjava.api.command.InspectContainerResponse;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Map;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.MountableFile;

/** PostgreSQL with the databases and the users of the stand. */
public final class Database extends PostgreSQLContainer {
    public Database() {
        super(System.getProperty("postgres.image"));
        withEnv(Map.of(
                "GRANTS_DB_OWNER_PASSWORD", Passwords.of("grants_owner"),
                "GRANTS_DB_PASSWORD", Passwords.of("grants_app"),
                "LETTERS_DB_OWNER_PASSWORD", Passwords.of("letters_owner"),
                "LETTERS_DB_PASSWORD", Passwords.of("letters_app")));
        withCopyFileToContainer(MountableFile.forHostPath("../deploy/postgres/databases.sh"), "/deploy/databases.sh");
    }

    @Override
    protected void containerIsStarted(InspectContainerResponse containerInfo) {
        super.containerIsStarted(containerInfo);
        makeDatabases();
    }

    /** The stand does it at every start. */
    void makeDatabases() {
        Commands.run(this, "sh", "/deploy/databases.sh");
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

    /** With everything that pg_dump has once written into this file on the class path, packed with gzip. */
    public String restored(String name, String owner, String dump) throws SQLException {
        String address = empty(name, owner);
        copyFileToContainer(MountableFile.forClasspathResource(dump), "/tmp/" + dump);
        Commands.run(
                this,
                "sh",
                "-c",
                "set -o pipefail; gunzip -c /tmp/%s | psql --quiet --set ON_ERROR_STOP=1 --username %s --dbname %s"
                        .formatted(dump, getUsername(), name));
        return address;
    }
}
