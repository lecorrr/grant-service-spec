package lab.grants.cases;

import static java.util.Comparator.comparing;
import static java.util.stream.Collectors.groupingBy;
import static java.util.stream.Collectors.mapping;
import static java.util.stream.Collectors.toList;
import static java.util.stream.Collectors.toMap;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lab.grants.rules.Money;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** What the rules made of every building. A building is known by its place in a version of the application. */
@Repository
class WeighingStore {
    private record Found(int place, BuildingFinding finding) {}

    private record Counted(int place, Calculation calculation) {}

    private final JdbcClient db;

    WeighingStore(JdbcClient db) {
        this.db = db;
    }

    void addFindings(UUID applicationId, int version, int place, List<BuildingFinding> findings) {
        for (BuildingFinding finding : findings) {
            db.sql("""
                            insert into building_findings (application_id, version, building, code)
                            values (:application, :version, :building, :code)""")
                    .param("application", applicationId)
                    .param("version", version)
                    .param("building", place)
                    .param("code", finding.name())
                    .update();
        }
    }

    void addCalculation(UUID applicationId, int version, int place, Calculation calculation) {
        db.sql("""
                        insert into calculations (application_id, version, building, floors, floors_source, edition,
                            price_kopecks, share_percent, cap_kopecks, amount_kopecks)
                        values (:application, :version, :building, :floors, :source, :edition,
                            :price, :share, :cap, :amount)""")
                .param("application", applicationId)
                .param("version", version)
                .param("building", place)
                .param("floors", calculation.floors().number())
                .param("source", calculation.floors().source().name())
                .param("edition", calculation.edition())
                .param("price", calculation.price().kopecks())
                .param("share", calculation.sharePercent())
                .param("cap", calculation.cap().kopecks())
                .param("amount", calculation.amount().kopecks())
                .update();
    }

    /** By the place of the building. One that nothing was found about is absent. */
    Map<Integer, List<BuildingFinding>> findings(UUID applicationId, int version) {
        return db
                .sql("""
                        select building, code from building_findings
                        where application_id = :application and version = :version""")
                .param("application", applicationId)
                .param("version", version)
                .query((row, index) ->
                        new Found(row.getInt("building"), BuildingFinding.valueOf(row.getString("code"))))
                .stream()
                .sorted(comparing(Found::finding))
                .collect(groupingBy(Found::place, mapping(Found::finding, toList())));
    }

    /** By the place of the building. One that has not been counted yet is absent. */
    Map<Integer, Calculation> calculations(UUID applicationId, int version) {
        return db
                .sql("""
                        select building, floors, floors_source, edition, price_kopecks, share_percent, cap_kopecks,
                               amount_kopecks
                        from calculations where application_id = :application and version = :version""")
                .param("application", applicationId)
                .param("version", version)
                .query((row, index) -> new Counted(
                        row.getInt("building"),
                        new Calculation(
                                new Calculation.Floors(
                                        row.getInt("floors"),
                                        Calculation.Source.valueOf(row.getString("floors_source"))),
                                row.getObject("edition", LocalDate.class),
                                new Money(row.getLong("price_kopecks")),
                                row.getInt("share_percent"),
                                new Money(row.getLong("cap_kopecks")),
                                new Money(row.getLong("amount_kopecks")))))
                .stream()
                .collect(toMap(Counted::place, Counted::calculation));
    }
}
