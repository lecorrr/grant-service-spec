package lab.registers;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class RegistersTest {
    private static final Path EXAMPLES = Path.of("../analysis/integrations/examples");

    private final Registers registers = new Registers(
            new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), "stand-token", StandSubjects.all());
    private final HttpClient http = HttpClient.newHttpClient();

    @AfterEach
    void close() {
        registers.close();
        http.close();
    }

    @Test
    void answersTheExampleSearch() throws Exception {
        HttpResponse<String> answer = post(example("search-subjects-request.xml"));

        assertThat(answer.statusCode()).isEqualTo(200);
        assertThat(answer.body())
                .contains("<xroad:id>4f1c7f0a-3c1e-4e0e-9a55-5f2f6f0f3a01</xroad:id>")
                .contains("<tns:code>99000028</tns:code>")
                .contains("<tns:id>5000028</tns:id>")
                .contains("<tns:state>1</tns:state>");
    }

    @Test
    void answersTheExampleQuestionForDetails() throws Exception {
        assertThat(post(example("subject-detail-request.xml")).body())
                .contains("<tns:olf_code>855</tns:olf_code>")
                .contains("<tns:role>3</tns:role><tns:first_middle_name>ОЛЕНА ПЕТРІВНА</tns:first_middle_name>")
                .contains("<tns:role>2</tns:role>");
    }

    @Test
    void anUnknownCodeIsAnEmptyListAndNotAnError() throws Exception {
        assertThat(post(example("search-subjects-request.xml").replace("99000028", "99000152"))
                        .body())
                .contains("<tns:SubjectList/>")
                .doesNotContain("errors");
    }

    @ParameterizedTest
    @CsvSource({
        "stand-token, other-token, <tns:errors>",
        "<xro:protocolVersion>4.0, <xro:protocolVersion>3.1, Client.InvalidProtocolVersion",
        "<xro:userId>grant-service, <xro:userId>, Client.MissingHeaderField",
        "2_MJU_EDR_prod, 9_OTHER, Server.ServerProxy.UnknownService",
        "<iden:serviceCode>SearchSubjects, <iden:serviceCode>DeleteSubjects, Server.ServerProxy.UnknownService",
        "</soapenv:Envelope>, </soapenv:Letter>, Client.InvalidXml",
    })
    void refusesAMessageThatIsWrong(String part, String wrong, String refusal) throws Exception {
        assertThat(post(example("search-subjects-request.xml").replace(part, wrong))
                        .body())
                .contains(refusal);
    }

    @ParameterizedTest
    @CsvSource({"fault, 500, Server.ServerProxy.ServiceFailed", "garbage, 200, <html>", "foreign, 200, SubjectList"})
    void canBeBrokenAndRepaired(String mode, int status, String part) throws Exception {
        assertThat(put("stand/edr/" + mode).statusCode()).isEqualTo(200);
        HttpResponse<String> broken = post(example("search-subjects-request.xml"));
        assertThat(broken.statusCode()).isEqualTo(status);
        assertThat(broken.body()).contains(part).doesNotContain("99000028");

        put("stand/edr/up");
        assertThat(post(example("search-subjects-request.xml")).body()).contains("99000028");
    }

    @Test
    void anUnknownModeIsRefused() throws Exception {
        assertThat(put("stand/edr/sleepy").statusCode()).isEqualTo(404);
        assertThat(get("health").body()).isEqualTo("up");
        assertThat(get("subjects").statusCode()).isEqualTo(404);
    }

    @Test
    void theStandHasEveryKindOfAnswer() {
        List<Subject> subjects = StandSubjects.all();

        assertThat(subjects).extracting(Subject::state).contains(1, 2);
        assertThat(subjects).extracting(Subject::formCode).contains(Subject.ASSOCIATION_FORM, "240");
        assertThat(subjects).allSatisfy(subject -> assertThat(subject.code()).startsWith("99"));
    }

    private static String example(String name) throws IOException {
        return Files.readString(EXAMPLES.resolve(name));
    }

    private HttpResponse<String> post(String message) throws Exception {
        return send("", request -> request.POST(BodyPublishers.ofString(message)));
    }

    private HttpResponse<String> put(String path) throws Exception {
        return send(path, request -> request.PUT(BodyPublishers.noBody()));
    }

    private HttpResponse<String> get(String path) throws Exception {
        return send(path, HttpRequest.Builder::GET);
    }

    private HttpResponse<String> send(String path, java.util.function.UnaryOperator<HttpRequest.Builder> method)
            throws Exception {
        HttpRequest.Builder request =
                HttpRequest.newBuilder(registers.address().resolve(path)).timeout(Duration.ofSeconds(5));
        return http.send(method.apply(request).build(), BodyHandlers.ofString(UTF_8));
    }
}
