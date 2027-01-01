package lab.grants;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.time.Duration;
import java.util.UUID;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Sees of the service what any other program would see: addresses, statuses and JSON. */
final class Client {
    static final JsonMapper JSON = JsonMapper.shared();
    private static final HttpClient HTTP = HttpClient.newHttpClient();

    record Answer(HttpResponse<String> response) {
        int status() {
            return response.statusCode();
        }

        JsonNode json() {
            return JSON.readTree(response.body());
        }

        String code() {
            return json().path("code").asString("");
        }
    }

    private final String address;

    Client(int port) {
        address = "http://127.0.0.1:" + port;
    }

    /** The token of an association's head. */
    String association(String code) {
        return signIn("associationCode", code);
    }

    /** The token of one of the agency's people. */
    String staff(String login) {
        return signIn("staff", login);
    }

    Answer submit(String token, String key, JsonNode application) {
        return submit("/api/v1/applications", token, key, application);
    }

    Answer submit(String token, JsonNode application) {
        return submit(token, UUID.randomUUID().toString(), application);
    }

    Answer submitInVersion2(String token, JsonNode application) {
        return submit("/api/v2/applications", token, UUID.randomUUID().toString(), application);
    }

    private Answer submit(String path, String token, String key, JsonNode application) {
        return send(request(path, token)
                .header("Idempotency-Key", key)
                .POST(BodyPublishers.ofString(application.toString())));
    }

    Answer post(String path, String token, JsonNode body) {
        return post(path, token, body.toString());
    }

    Answer post(String path, String token, String body) {
        return send(request(path, token).POST(BodyPublishers.ofString(body)));
    }

    Answer get(String path, String token) {
        return send(request(path, token).GET());
    }

    /** For requests that the others are too well-behaved for. */
    HttpRequest.Builder request(String path) {
        return HttpRequest.newBuilder(URI.create(address + path))
                .timeout(Duration.ofSeconds(20))
                .header("Content-Type", "application/json");
    }

    Answer send(HttpRequest.Builder request) {
        try {
            return new Answer(HTTP.send(request.build(), BodyHandlers.ofString()));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    private HttpRequest.Builder request(String path, String token) {
        return request(path).header("Authorization", "Bearer " + token);
    }

    private String signIn(String who, String name) {
        String body = JSON.createObjectNode().put(who, name).toString();
        return send(request("/stand/sign-in").POST(BodyPublishers.ofString(body)))
                .json()
                .path("token")
                .asString();
    }
}
