package lab.grants.cases;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** The numbers of the records office. They have no gaps, so two transactions that want one go one after the other. */
@Repository
class NumberStore {
    enum Kind {
        APPLICATION("ДЗ"),
        DECISION("Р");

        private final String prefix;

        Kind(String prefix) {
            this.prefix = prefix;
        }
    }

    private final JdbcClient db;

    NumberStore(JdbcClient db) {
        this.db = db;
    }

    String next(Kind kind, int year) {
        int number = db.sql("""
                        insert into numbers as counter (kind, year, last) values (:kind, :year, 1)
                        on conflict (kind, year) do update set last = counter.last + 1
                        returning last""")
                .param("kind", kind.name())
                .param("year", year)
                .query(Integer.class)
                .single();
        return "%s-%d-%06d".formatted(kind.prefix, year, number);
    }
}
