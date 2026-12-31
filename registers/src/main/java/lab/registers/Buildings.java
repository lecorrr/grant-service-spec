package lab.registers;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

/** Answers GetBuildingByIdentifier as analysis/integrations/buildings.openapi.yaml describes it. */
public final class Buildings extends Register {
    private static final String SERVICE = "SEVDEIR-TEST/GOV/99000005/BUILDINGS/GetBuildingByIdentifier_v1";
    private static final List<String> REQUIRED = List.of("Uxp-Client", "Uxp-Service", "Uxp-QueryID");
    private static final Pattern QUESTION = Pattern.compile("identifier=(\\d{32})");

    private final Map<String, Building> buildings = new ConcurrentHashMap<>();

    Buildings(List<Building> buildings) {
        buildings.forEach(this::put);
    }

    public void put(Building building) {
        buildings.put(building.identifier(), building);
    }

    @Override
    Reply answer(HttpExchange question) {
        Headers headers = question.getRequestHeaders();
        if (!REQUIRED.stream().allMatch(headers::containsKey)) {
            return Reply.text(400, "Required headers: " + REQUIRED);
        }
        if (!SERVICE.equals(headers.getFirst("Uxp-Service"))) {
            return Reply.text(404, "Unknown service");
        }
        Matcher asked =
                QUESTION.matcher(Objects.toString(question.getRequestURI().getQuery(), ""));
        if (!asked.matches()) {
            return Reply.text(400, "identifier has to be 32 digits");
        }
        String identifier = asked.group(1);
        return known(identifier, buildings.get(identifier));
    }

    @Override
    Reply fault() {
        return Reply.text(502, "The register behind Trembita does not answer");
    }

    @Override
    Reply foreign() {
        return known("0".repeat(32), null);
    }

    private static Reply known(String identifier, @Nullable Building building) {
        return new Reply(200, "application/json", """
                {"identifier": "%s", "found": %b%s}""".formatted(
                        identifier, building != null, building == null ? "" : details(building)));
    }

    private static String details(Building building) {
        Integer floors = building.floorsAboveGround();
        return """
                , "building": {"status": "%s", "address": "%s"%s}""".formatted(
                        building.status(),
                        building.address().replace("\\", "\\\\").replace("\"", "\\\""),
                        floors == null ? "" : ", \"floorsAboveGround\": " + floors);
    }
}
