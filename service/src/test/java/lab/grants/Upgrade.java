package lab.grants;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Map;
import java.util.TreeMap;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * A database that an older version has left behind, and this version at work on it.
 *
 * @param sent what the applications are about and what was paid for, as the older version had it in its tables
 * @param kept the same, as this version told it right after its start
 */
record Upgrade(String database, OwnService service, Map<String, JsonNode> sent, Map<String, JsonNode> kept)
        implements AutoCloseable {
    static Upgrade from(String version) throws SQLException {
        String database = FullService.databaseOfVersion(version, "of_version_" + version.replace('.', '_'));
        Map<String, JsonNode> sent = sent(database);
        FullService.migrate(database, FullService.OBSERVER_PASSWORD);
        OwnService service = OwnService.start(database, Map.of());
        return new Upgrade(database, service, sent, kept(service.client(), sent));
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

    /** By the applications. Before version 0.2 a building had no identifier. */
    private static Map<String, JsonNode> sent(String database) throws SQLException {
        Map<String, JsonNode> sent = new TreeMap<>();
        try (Connection superuser = FullService.superuser(database);
                Statement statement = superuser.createStatement();
                ResultSet rows = statement.executeQuery("""
                        select v.application_id, jsonb_strip_nulls(jsonb_build_object(
                            'building', jsonb_build_object(
                                'identifier', to_jsonb(v) -> 'building_identifier', 'address', v.address,
                                'floors', v.floors, 'apartments', v.apartments, 'lifts', v.lifts),
                            'paid', (
                                select to_char(amount_kopecks / 100.0, 'FM999999999990.00')
                                from grants.decisions where application_id = v.application_id),
                            'equipment', (
                                select jsonb_agg(jsonb_build_object('kind', kind, 'name', name, 'quantity', quantity,
                                    'price', to_char(price_kopecks / 100.0, 'FM999999999990.00')) order by position)
                                from grants.equipment_items
                                where application_id = v.application_id and version = v.version)))
                        from grants.application_versions v
                        where version = (
                            select max(version) from grants.application_versions
                            where application_id = v.application_id)""")) {
            while (rows.next()) {
                sent.put(rows.getString(1), Client.JSON.readTree(rows.getString(2)));
            }
        }
        return sent;
    }

    private static Map<String, JsonNode> kept(Client client, Map<String, JsonNode> sent) {
        String specialist = client.staff("ilnytskyi");
        Map<String, JsonNode> kept = new TreeMap<>();
        for (String id : sent.keySet()) {
            JsonNode file = client.get("/api/v1/applications/" + id + "/case", specialist)
                    .json();
            ObjectNode about = Client.JSON.createObjectNode();
            about.set("building", file.at("/data/building"));
            about.set("equipment", file.at("/data/equipment"));
            file.at("/decision/amount").asStringOpt().ifPresent(amount -> about.put("paid", amount));
            kept.put(id, about);
        }
        return kept;
    }
}
