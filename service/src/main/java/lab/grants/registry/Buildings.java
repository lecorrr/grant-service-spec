package lab.grants.registry;

import java.net.URI;
import java.net.http.HttpRequest;
import java.time.Duration;
import java.util.UUID;
import lab.grants.cases.BuildingRegistry;
import lab.grants.cases.BuildingReply;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.MapperFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * Asks as analysis/integrations/buildings.openapi.yaml says. An answer that breaks this contract is no answer: it must
 * never look like a building that does not exist.
 */
@Component
class Buildings implements BuildingRegistry {
    private static final Logger LOG = LoggerFactory.getLogger(Buildings.class);
    private static final int OK = 200;
    private static final int MOST_FLOORS = 200;

    /** What the register adds to its answers later is not looked at. What it has now must keep its type. */
    private static final JsonMapper JSON = JsonMapper.builder()
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, DeserializationFeature.ACCEPT_FLOAT_AS_INT)
            .disable(MapperFeature.ALLOW_COERCION_OF_SCALARS)
            .build();

    private record Content(
            @Nullable String identifier,
            @Nullable Boolean found,
            @Nullable Details building) {}

    private record Details(
            @Nullable String status,
            @Nullable String address,
            @Nullable Integer floorsAboveGround) {}

    private final BuildingsProperties properties;
    private final Gateway gateway;

    Buildings(BuildingsProperties properties) {
        this.properties = properties;
        this.gateway = new Gateway(properties.answerTimeout(), properties.interval());
    }

    @Override
    public Duration longestWait() {
        return gateway.longestWait();
    }

    @Override
    public synchronized BuildingReply ask(String buildingIdentifier, UUID messageId) {
        gateway.waitForTurn();
        try {
            return read(gateway.send(question(buildingIdentifier, messageId)), buildingIdentifier);
        } catch (NoAnswer e) {
            LOG.warn("The buildings register gave no answer to {}: {}", messageId, e.why());
            return new BuildingReply.Unavailable(e.why());
        }
    }

    private HttpRequest question(String identifier, UUID messageId) {
        return HttpRequest.newBuilder(URI.create(properties.url() + "?identifier=" + identifier))
                .header("Uxp-Client", properties.client().address())
                .header("Uxp-Service", properties.service().address() + "/" + properties.operation())
                .header("Uxp-QueryID", messageId.toString())
                .GET()
                .build();
    }

    /** Even 404 is no answer: a security server says it, too, when it does not know the service. */
    private static BuildingReply read(Gateway.Answer answer, String identifier) throws NoAnswer {
        if (answer.status() != OK) {
            throw new NoAnswer("status " + answer.status());
        }
        Content content = content(answer.body());
        if (!identifier.equals(content.identifier())) {
            throw new NoAnswer("answers about another building");
        }
        if (content.found() == null) {
            throw new NoAnswer("does not say whether it is found");
        }
        if (!content.found()) {
            return new BuildingReply.NotFound();
        }
        if (content.building() == null) {
            throw new NoAnswer("found, but nothing about it");
        }
        return found(content.building());
    }

    private static BuildingReply found(Details building) throws NoAnswer {
        Integer floors = building.floorsAboveGround();
        if (floors != null && (floors < 1 || floors > MOST_FLOORS)) {
            throw new NoAnswer("impossible number of floors");
        }
        if (building.address() == null || building.address().isBlank()) {
            throw new NoAnswer("no address");
        }
        return new BuildingReply.Found(status(building.status()), building.address(), floors);
    }

    private static BuildingReply.Status status(@Nullable String word) throws NoAnswer {
        for (BuildingReply.Status known : BuildingReply.Status.values()) {
            if (known.name().equals(word)) {
                return known;
            }
        }
        throw new NoAnswer("unknown status");
    }

    private static Content content(byte[] body) throws NoAnswer {
        try {
            Content content = JSON.readValue(body, Content.class);
            if (content != null) {
                return content;
            }
        } catch (JacksonException e) {
            // Its message quotes the answer, and nobody knows what is in there.
        }
        throw new NoAnswer("not the JSON of the contract");
    }
}
