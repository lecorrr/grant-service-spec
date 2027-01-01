package lab.grants.cases;

import static java.util.stream.Collectors.groupingBy;
import static java.util.stream.Collectors.mapping;
import static java.util.stream.Collectors.toList;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import lab.grants.cases.Submission.Building;
import lab.grants.cases.Submission.Contact;
import lab.grants.cases.Submission.Equipment;
import lab.grants.cases.Submission.EquipmentKind;
import lab.grants.cases.Submission.Meeting;
import lab.grants.rules.ApplicationStatus;
import lab.grants.rules.Deadlines;
import lab.grants.rules.Kyiv;
import lab.grants.rules.Money;
import lab.grants.rules.PersonName;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class ApplicationStore {
    private record Item(int building, Equipment equipment) {}

    private static final String APPLICATIONS = """
            select id, number, association_code, status, registered_on, decide_by, extended_on, reminded_on
            from applications
            """;

    /** An association has one of these at most. The others are history. */
    private static final String LIVE = " status not in ('REFUSED', 'CLOSED', 'WITHDRAWN')";

    private final JdbcClient db;

    ApplicationStore(JdbcClient db) {
        this.db = db;
    }

    /** From here to the end of the transaction no other submission of this association gets through. */
    void queueSubmissionsOf(String associationCode) {
        db.sql("select pg_advisory_xact_lock(hashtextextended(:code, 0))")
                .param("code", associationCode)
                .query((row, index) -> true)
                .single();
    }

    UUID insert(String number, NewApplication application, LocalDate registeredOn, LocalDate decideBy, Instant at) {
        UUID id = db.sql("""
                        insert into applications
                            (number, association_code, submission_key, status, registered_on, decide_by)
                        values (:number, :code, :key, :status, :registeredOn, :decideBy)
                        returning id""")
                .param("number", number)
                .param("code", application.associationCode())
                .param("key", application.submissionKey())
                .param("status", ApplicationStatus.REGISTERED.name())
                .param("registeredOn", registeredOn)
                .param("decideBy", decideBy)
                .query(UUID.class)
                .single();
        insertVersion(id, 1, application.submission(), at);
        return id;
    }

    void addVersion(UUID id, Submission submission, Instant at) {
        insertVersion(id, currentVersion(id) + 1, submission, at);
    }

    int currentVersion(UUID id) {
        return db.sql("select max(version) from application_versions where application_id = :id")
                .param("id", id)
                .query(Integer.class)
                .single();
    }

    /** The day of the latest version. */
    LocalDate receivedOn(UUID id) {
        return db.sql("select max(submitted_at) as received_at from application_versions where application_id = :id")
                .param("id", id)
                .query((row, index) -> receivedOn(row))
                .single();
    }

    Application get(UUID id) {
        return find(id).orElseThrow();
    }

    Optional<Application> find(UUID id) {
        return db.sql(APPLICATIONS + "where id = :id")
                .param("id", id)
                .query(ApplicationStore::application)
                .optional();
    }

    /** Whoever changes an application locks it first, so what was read stays true until the end of the transaction. */
    Optional<Application> lock(UUID id) {
        return db.sql(APPLICATIONS + "where id = :id for update")
                .param("id", id)
                .query(ApplicationStore::application)
                .optional();
    }

    Optional<Application> bySubmissionKey(String associationCode, String submissionKey) {
        return db.sql(APPLICATIONS + "where association_code = :code and submission_key = :key")
                .param("code", associationCode)
                .param("key", submissionKey)
                .query(ApplicationStore::application)
                .optional();
    }

    Optional<Application> activeOf(String associationCode) {
        return db.sql(APPLICATIONS + "where association_code = :code and" + LIVE)
                .param("code", associationCode)
                .query(ApplicationStore::application)
                .optional();
    }

    List<UUID> underWay() {
        return db.sql("select id from applications where status <> 'APPROVED' and" + LIVE + " order by id")
                .query(UUID.class)
                .list();
    }

    /** One association has a handful of them, so there are no pages. */
    List<Application> allOf(String associationCode) {
        return db.sql(APPLICATIONS + "where association_code = :code order by id desc")
                .param("code", associationCode)
                .query(ApplicationStore::application)
                .list();
    }

    /** As the latest version names it, if it does. */
    Optional<String> buildingOf(UUID id) {
        return db.sql("""
                        select identifier from application_buildings
                        where application_id = :id order by version desc limit 1""")
                .param("id", id)
                .query((row, index) -> Optional.ofNullable(row.getString("identifier")))
                .single();
    }

    /** The numbers of the other applications for this building that got the money or still may. */
    List<String> othersFor(String buildingIdentifier, UUID id) {
        return db.sql("""
                        select a.number from application_buildings b join applications a on a.id = b.application_id
                        where b.identifier = :building and a.id <> :id
                            and b.version = (select max(version) from application_versions where application_id = a.id)
                            and""" + LIVE + " order by a.number")
                .param("building", buildingIdentifier)
                .param("id", id)
                .query(String.class)
                .list();
    }

    Submission submission(UUID id, int version) {
        List<Building> buildings = buildings(id, version);
        return db.sql("""
                        select head_last_name, head_first_name, head_middle_name, email, phone, meeting_number,
                               meeting_held_on
                        from application_versions where application_id = :id and version = :version""")
                .param("id", id)
                .param("version", version)
                .query((row, index) -> new Submission(
                        new PersonName(
                                row.getString("head_last_name"),
                                row.getString("head_first_name"),
                                row.getString("head_middle_name")),
                        new Contact(row.getString("email"), row.getString("phone")),
                        buildings,
                        new Meeting(row.getString("meeting_number"), Rows.day(row, "meeting_held_on"))))
                .single();
    }

    private List<Building> buildings(UUID id, int version) {
        Map<Integer, List<Equipment>> equipment = db
                .sql("""
                        select building, kind, name, quantity, price_kopecks from equipment_items
                        where application_id = :id and version = :version order by building, position""")
                .param("id", id)
                .param("version", version)
                .query((row, index) -> new Item(
                        row.getInt("building"),
                        new Equipment(
                                EquipmentKind.valueOf(row.getString("kind")),
                                row.getString("name"),
                                row.getInt("quantity"),
                                new Money(row.getLong("price_kopecks")))))
                .list()
                .stream()
                .collect(groupingBy(Item::building, mapping(Item::equipment, toList())));
        return db.sql("""
                        select position, identifier, address, floors, apartments, lifts from application_buildings
                        where application_id = :id and version = :version order by position""")
                .param("id", id)
                .param("version", version)
                .query((row, index) -> new Building(
                        row.getString("identifier"),
                        row.getString("address"),
                        row.getInt("floors"),
                        row.getInt("apartments"),
                        row.getInt("lifts"),
                        equipment.getOrDefault(row.getInt("position"), List.of())))
                .list();
    }

    /** Whoever has the application next was not reminded yet. */
    void move(Application application, ApplicationStatus next) {
        if (!application.status().canBecome(next)) {
            throw new IllegalStateException(
                    "%s is %s and cannot become %s".formatted(application.number(), application.status(), next));
        }
        db.sql("update applications set status = :status, reminded_on = null where id = :id")
                .param("status", next.name())
                .param("id", application.id())
                .update();
    }

    void decideBy(UUID id, LocalDate day) {
        db.sql("update applications set decide_by = :day where id = :id")
                .param("day", day)
                .param("id", id)
                .update();
    }

    void extendedOn(UUID id, LocalDate day) {
        db.sql("update applications set extended_on = :day where id = :id")
                .param("day", day)
                .param("id", id)
                .update();
    }

    void remindedOn(UUID id, LocalDate day) {
        db.sql("update applications set reminded_on = :day where id = :id")
                .param("day", day)
                .param("id", id)
                .update();
    }

    /** The queue in the order of its terms, from the place where the page before ended. */
    List<WorkItem> queue(Collection<ApplicationStatus> statuses, WorkItem.Place after, int limit, Deadlines deadlines) {
        return db.sql("""
                        select a.id, a.number, a.association_code, a.status, a.registered_on, a.decide_by, a.extended_on,
                               a.reminded_on, c.name, v.received_at
                        from applications a
                        cross join lateral (
                            select max(submitted_at) as received_at from application_versions
                            where application_id = a.id) v
                        left join lateral (
                            select name from registry_checks
                            where application_id = a.id and outcome = 'FOUND' order by id desc limit 1) c on true
                        where a.status in (:statuses) and (a.decide_by, a.id) > (:day, :id)
                        order by a.decide_by, a.id
                        limit :limit""")
                .param("statuses", statuses.stream().map(Enum::name).toList())
                .param("day", after.decideBy())
                .param("id", after.id())
                .param("limit", limit)
                .query((row, index) -> {
                    Application application = application(row, index);
                    return new WorkItem(
                            application, row.getString("name"), NoticeDays.of(application, receivedOn(row), deadlines));
                })
                .list();
    }

    private void insertVersion(UUID id, int version, Submission submission, Instant at) {
        db.sql("""
                        insert into application_versions
                            (application_id, version, submitted_at, head_last_name, head_first_name, head_middle_name,
                             email, phone, meeting_number, meeting_held_on)
                        values (:id, :version, :at, :lastName, :firstName, :middleName, :email, :phone, :meeting,
                                :heldOn)""")
                .param("id", id)
                .param("version", version)
                .param("at", Rows.at(at))
                .param("lastName", submission.head().lastName())
                .param("firstName", submission.head().firstName())
                .param("middleName", submission.head().middleName())
                .param("email", submission.contact().email())
                .param("phone", submission.contact().phone())
                .param("meeting", submission.meeting().number())
                .param("heldOn", submission.meeting().heldOn())
                .update();
        int position = 0;
        for (Building building : submission.buildings()) {
            position++;
            insertBuilding(id, version, position, building);
        }
    }

    private void insertBuilding(UUID id, int version, int number, Building building) {
        db.sql("""
                        insert into application_buildings
                            (application_id, version, position, identifier, address, floors, apartments, lifts)
                        values (:id, :version, :number, :identifier, :address, :floors, :apartments, :lifts)""")
                .param("id", id)
                .param("version", version)
                .param("number", number)
                .param("identifier", building.identifier())
                .param("address", building.address())
                .param("floors", building.floors())
                .param("apartments", building.apartments())
                .param("lifts", building.lifts())
                .update();
        int position = 0;
        for (Equipment item : building.equipment()) {
            position++;
            db.sql("""
                            insert into equipment_items
                                (application_id, version, building, position, kind, name, quantity, price_kopecks)
                            values (:id, :version, :building, :position, :kind, :name, :quantity, :price)""")
                    .param("id", id)
                    .param("version", version)
                    .param("building", number)
                    .param("position", position)
                    .param("kind", item.kind().name())
                    .param("name", item.name())
                    .param("quantity", item.quantity())
                    .param("price", item.price().kopecks())
                    .update();
        }
    }

    private static Application application(ResultSet row, int index) throws SQLException {
        return new Application(
                row.getObject("id", UUID.class),
                row.getString("number"),
                row.getString("association_code"),
                ApplicationStatus.valueOf(row.getString("status")),
                Rows.day(row, "registered_on"),
                Rows.day(row, "decide_by"),
                Rows.dayOrNull(row, "extended_on"),
                Rows.dayOrNull(row, "reminded_on"));
    }

    private static LocalDate receivedOn(ResultSet row) throws SQLException {
        return Kyiv.dayOf(Rows.instant(row, "received_at"));
    }
}
