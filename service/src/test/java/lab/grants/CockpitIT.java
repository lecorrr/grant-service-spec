package lab.grants;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.io.IOException;
import java.net.CookieManager;
import java.net.HttpCookie;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.operaton.bpm.engine.AuthorizationException;
import org.operaton.bpm.engine.IdentityService;
import org.operaton.bpm.engine.RuntimeService;
import org.operaton.bpm.engine.TaskService;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;

/** Cockpit is for looking at applications on the diagram. Whoever could act there would go round every rule. */
class CockpitIT extends FullService {
    private static final String ENGINE = "/operaton/api/engine/engine/default";

    @Autowired
    private TaskService tasks;

    @Autowired
    private RuntimeService processes;

    @Autowired
    private IdentityService identities;

    private final CookieManager cookies = new CookieManager();
    private final HttpClient browser =
            HttpClient.newBuilder().cookieHandler(cookies).build();

    @Test
    void observerFindsAnApplicationByItsNumber() throws Exception {
        Filed filed = inReview();
        signIn();

        JsonNode found = Client.JSON.readTree(get(ENGINE + "/process-instance?businessKey=" + encoded(filed.number()))
                .body());

        assertThat(found.size()).isEqualTo(1);
        assertThat(get(ENGINE + "/process-definition/"
                                + found.path(0).path("definitionId").asString() + "/xml")
                        .body())
                .contains("Запитати ЄДР");
    }

    /** Each of them belongs to another page of Cockpit. */
    @ParameterizedTest
    @ValueSource(
            strings = {
                "/user/observer/profile",
                "/task/report/candidate-group-count",
                "/deployment",
                "/decision-definition",
                "/decision-requirements-definition",
                "/history/decision-instance"
            })
    void observerSeesEveryPage(String question) throws Exception {
        inReview();
        signIn();

        HttpResponse<String> answer = get(ENGINE + question);

        assertThat(answer.statusCode()).isEqualTo(200);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/process-instance", "/task/count", "/history/task/count", "/group"})
    void observerMayAskWithPostToo(String question) throws Exception {
        signIn();

        assertThat(post(ENGINE + question, "{}").statusCode()).isEqualTo(200);
    }

    /** Refused with 403: at a 401 Cockpit would send the observer back to the sign-in. */
    @Test
    void observerCannotAct() throws Exception {
        Filed filed = inReview();
        signIn();
        String task = task(filed);

        assertThat(post(ENGINE + "/task/" + task + "/complete", "{}").statusCode())
                .isEqualTo(403);
        assertThat(post(ENGINE + "/process-definition/key/grant-application/start", "{}")
                        .statusCode())
                .isEqualTo(403);
        assertThat(post(ENGINE + "/message", "{\"messageName\": \"application-submitted\"}")
                        .statusCode())
                .isEqualTo(403);
        assertThat(status(filed)).isEqualTo("IN_REVIEW");
    }

    /** Should a path to it ever be open by mistake. */
    @Test
    void engineItselfRefusesTheObserver() {
        Filed filed = inReview();
        String task = task(filed);
        String process = tasks.createTaskQuery().taskId(task).singleResult().getProcessInstanceId();
        identities.setAuthenticatedUserId("observer");
        try {
            assertThatExceptionOfType(AuthorizationException.class).isThrownBy(() -> tasks.complete(task));
            assertThatExceptionOfType(AuthorizationException.class)
                    .isThrownBy(() -> processes.setVariable(process, "amount", "1"));
            assertThatExceptionOfType(AuthorizationException.class)
                    .isThrownBy(() -> processes.deleteProcessInstance(process, "because"));
        } finally {
            identities.clearAuthentication();
        }
        assertThat(status(filed)).isEqualTo("IN_REVIEW");
    }

    @Test
    @DisplayName("AC-N04.1 Cockpit shows nothing without its own password")
    void nothingWithoutAPassword() throws Exception {
        // Not as the observer: after a wrong password the engine turns the same user away for some seconds.
        assertThat(signIn("nobody", "Guess-1").statusCode()).isEqualTo(401);
        assertThat(get(ENGINE + "/process-instance").statusCode()).isEqualTo(401);
        String staff = client.staff("kindrat");
        assertThat(client.get(ENGINE + "/process-instance", staff).status()).isEqualTo(401);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "/operaton/app/tasklist/default/",
                "/operaton/app/admin/default/",
                "/operaton/app/admin/default/setup/",
                "/operaton/app/welcome/default/",
                "/operaton/api/admin/setup/default/user/create",
                "/engine-rest/process-instance"
            })
    void otherPagesOfTheEngineAreClosed(String page) throws Exception {
        assertThat(get(page).statusCode()).isIn(401, 403);
        assertThat(post(page, "{}").statusCode()).isIn(401, 403);
    }

    private String task(Filed filed) {
        return tasks.createTaskQuery()
                .processInstanceBusinessKey(filed.number())
                .singleResult()
                .getId();
    }

    private void signIn() throws IOException, InterruptedException {
        assertThat(signIn("observer", OBSERVER_PASSWORD).statusCode()).isEqualTo(200);
        // With the next page comes the token that every POST has to bring.
        get("/operaton/app/cockpit/default/");
    }

    private HttpResponse<String> signIn(String user, String password) throws IOException, InterruptedException {
        get("/operaton/app/cockpit/default/");
        return send(request("/operaton/api/admin/auth/user/default/login/cockpit")
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(BodyPublishers.ofString("username=" + user + "&password=" + encoded(password))));
    }

    private HttpResponse<String> get(String path) throws IOException, InterruptedException {
        return send(request(path).GET());
    }

    private HttpResponse<String> post(String path, String body) throws IOException, InterruptedException {
        return send(request(path).header("Content-Type", "application/json").POST(BodyPublishers.ofString(body)));
    }

    private HttpRequest.Builder request(String path) {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path));
        List<HttpCookie> forgery = cookies.getCookieStore().getCookies().stream()
                .filter(cookie -> cookie.getName().equals("XSRF-TOKEN"))
                .toList();
        forgery.forEach(cookie -> request.header("X-XSRF-TOKEN", cookie.getValue()));
        return request;
    }

    private HttpResponse<String> send(HttpRequest.Builder request) throws IOException, InterruptedException {
        return browser.send(request.build(), BodyHandlers.ofString());
    }

    private static String encoded(String text) {
        return URLEncoder.encode(text, StandardCharsets.UTF_8);
    }
}
