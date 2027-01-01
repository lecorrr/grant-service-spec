package lab.grants;

import static org.awaitility.Awaitility.await;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

/**
 * For two things that happen in the same moment. Whoever adds a row to this table is stopped there, with everything that
 * it has read and locked before, and goes on when the barrier is closed.
 */
record Barrier(Connection connection) implements AutoCloseable {
    static Barrier at(String table) throws SQLException {
        Connection connection = FullService.superuser(FullService.database("grants"));
        connection.setAutoCommit(false);
        try (Statement sql = connection.createStatement()) {
            sql.execute("lock table %s in share mode".formatted(table));
        }
        return new Barrier(connection);
    }

    /** Until so many wait at the table, or for somebody who waits there. */
    void awaitWaiting(int sessions) {
        await().until(() -> {
            try (Statement sql = connection.createStatement();
                    ResultSet waiting = sql.executeQuery("""
                            select count(*) >= %d from pg_stat_activity
                            where datname = current_database() and wait_event_type = 'Lock'""".formatted(sessions))) {
                waiting.next();
                return waiting.getBoolean(1);
            }
        });
    }

    @Override
    public void close() throws SQLException {
        connection.close();
    }
}
