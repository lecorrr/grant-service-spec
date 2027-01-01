package lab.grants.cases;

import java.time.LocalDate;
import java.util.Set;
import lab.grants.rules.WorkingCalendar;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class CalendarStore {
    private final JdbcClient db;

    CalendarStore(JdbcClient db) {
        this.db = db;
    }

    WorkingCalendar read() {
        return new WorkingCalendar(Set.copyOf(db.sql("select day from calendar_exceptions")
                .query(LocalDate.class)
                .list()));
    }
}
