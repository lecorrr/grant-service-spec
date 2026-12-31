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
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import tools.jackson.databind.json.JsonMapper;

class RegistersTest {
    private static final Path EXAMPLES = Path.of("../analysis/integrations/examples");
    private static final String SERVICE = "SEVDEIR-TEST/GOV/99000005/BUILDINGS/GetBuildingByIdentifier_v1";
    private static final JsonMapper JSON = JsonMapper.shared();

    private final Registers registers = new Registers(
            new InetSocketAddress(InetAddress.getLoopbackAddress(), 0),
            "stand-token",
            StandSubjects.all(),
            StandBuildings.all());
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

    @ParameterizedTest
    @CsvSource({
        "99000002800000012026011530000028, building-found.json",
        "99000004000000012026011530000040, building-floors-unknown.json",
        "99000006300000012025060230000063, building-cancelled.json",
        "99000009200000012026011530000092, building-not-found.json"
    })
    void answersAboutBuildingsLikeTheExamples(String identifier, String example) throws Exception {
        HttpResponse<String> answer = building(identifier, SERVICE);

        assertThat(answer.statusCode()).isEqualTo(200);
        assertThat(answer.headers().firstValue("Content-Type")).contains("application/json; charset=utf-8");
        assertThat(JSON.readTree(answer.body())).isEqualTo(JSON.readTree(example(example)));
    }

    @Test
    void aQuotationMarkDoesNotSpoilTheAnswer() throws Exception {
        String identifier = "99000002800000012026011530000001";
        String address = "м. Київ, вул. Прикладна, 12, корпус \"Б\", секція А\\Б";
        registers.buildings().put(Building.active(identifier, address, 9));

        assertThat(JSON.readTree(building(identifier, SERVICE).body())
                        .at("/building/address")
                        .asString())
                .isEqualTo(address);
    }

    @ParameterizedTest
    @CsvSource({
        "9900000280, SEVDEIR-TEST/GOV/99000005/BUILDINGS/GetBuildingByIdentifier_v1, 400",
        "99000002800000012026011530000028, SEVDEIR-TEST/GOV/99000005/BUILDINGS/GetBuilding_v1, 404"
    })
    void refusesAQuestionThatIsWrong(String identifier, String service, int status) throws Exception {
        assertThat(building(identifier, service).statusCode()).isEqualTo(status);
    }

    @Test
    void aQuestionNeedsTheHeadersOfTrembita() throws Exception {
        assertThat(get("restapi?identifier=99000002800000012026011530000028").statusCode())
                .isEqualTo(400);
    }

    @ParameterizedTest
    @CsvSource({"fault, 502, not answer", "garbage, 200, <html>", "foreign, 200, 00000000000000000000000000000000"})
    void oneRegisterBreaksAndTheOtherDoesNotNotice(String mode, int status, String part) throws Exception {
        assertThat(put("stand/buildings/" + mode).statusCode()).isEqualTo(200);
        HttpResponse<String> broken = building("99000002800000012026011530000028", SERVICE);
        assertThat(broken.statusCode()).isEqualTo(status);
        assertThat(broken.body()).contains(part).doesNotContain("Прикладна");
        assertThat(post(example("search-subjects-request.xml")).body()).contains("99000028");

        put("stand/buildings/up");
        assertThat(building("99000002800000012026011530000028", SERVICE).body()).contains("Прикладна");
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
        assertThat(StandBuildings.all()).extracting(Building::status).contains(Building.Status.values());
        assertThat(StandBuildings.all()).extracting(Building::floorsAboveGround).containsNull();
        assertThat(StandBuildings.all())
                .allSatisfy(building -> assertThat(building.identifier()).matches("99\\d{30}"));
    }

    private static String example(String name) throws IOException {
        return Files.readString(EXAMPLES.resolve(name));
    }

    private HttpResponse<String> building(String identifier, String service) throws Exception {
        return send(
                "restapi?identifier=" + identifier,
                request -> request.header("Uxp-Service", service)
                        .header("Uxp-Client", "SEVDEIR-TEST/GOV/99000011/GRANTS")
                        .header("Uxp-QueryID", "5b0c3a52-7f7e-4a55-9b0e-0d6f1f3c2a10"));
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

    private HttpResponse<String> send(String path, UnaryOperator<HttpRequest.Builder> method) throws Exception {
        HttpRequest.Builder request =
                HttpRequest.newBuilder(registers.address().resolve(path)).timeout(Duration.ofSeconds(5));
        return http.send(method.apply(request).build(), BodyHandlers.ofString(UTF_8));
    }
}
