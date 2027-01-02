package lab.grants;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.rabbitmq.client.AMQP.BasicProperties;
import java.net.http.HttpRequest.BodyPublishers;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import lab.registers.Mode;
import lab.registers.Subject;
import lab.testkit.LettersContract;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import tools.jackson.databind.node.ObjectNode;

@ExtendWith(OutputCaptureExtension.class)
class PersonalDataIT extends FullService {
    private static final Logger LOG = LoggerFactory.getLogger(PersonalDataIT.class);

    /** Parts of words that no other test uses, each as the applicant writes it and as the register does. */
    private static final List<String> PERSONAL = List.of(
            "Ґедзь", "ҐЕДЗЬ", "Єфросинія", "ЄФРОСИНІЯ", "Юхимівна", "ЮХИМІВНА", "frosia", "504445566", "Потаємна");

    @Test
    @DisplayName("AC-N01.1 No name, address, telephone or token gets into the log, whatever goes wrong")
    void logNamesNobody(CapturedOutput log) {
        LOG.info("Ґ is printed as it is");
        Filed filed = wholeWay();
        everythingGoesWrong();
        LOG.info("The last line");

        assertThat(log.getAll())
                .contains("Ґ is printed as it is", "The last line")
                .doesNotContain(PERSONAL)
                .doesNotContain(filed.token());
    }

    @ParameterizedTest(name = "AC-N01.1 Addresses of {0} carry identifiers and nothing else")
    @ValueSource(strings = {"v1", "v2"})
    @SuppressWarnings("unchecked")
    void addressesNameNobody(String version) {
        Map<String, Object> contract = Samples.contract(version);

        assertThat(((Map<String, ?>) contract.get("paths")).keySet())
                .allSatisfy(
                        path -> assertThat(path.replace("{applicationId}", "")).doesNotContain("{"));
        assertThat(contract.toString().split("in=query", -1)).hasSize(3);
        assertThat(contract.toString()).contains("name=after, in=query", "name=limit, in=query");
    }

    @Test
    @DisplayName("AC-N01.2 The process engine keeps identifiers, numbers and codes, and nobody's name")
    void engineNamesNobody() {
        Filed filed = wholeWay();

        assertThat(placesInTheEngine(filed.number())).isNotEmpty();
        for (String word : PERSONAL) {
            assertThat(placesInTheEngine(word)).as(word).isEmpty();
        }
        assertThat(db.sql("select distinct name_ from public.act_hi_varinst")
                        .query(String.class)
                        .list())
                .containsExactlyInAnyOrder(
                        "applicationId",
                        "registeredOn",
                        "decideBy",
                        "remindAt",
                        "found",
                        "state",
                        "legalFormCode",
                        "headMatches",
                        "building",
                        "buildingOutcome",
                        "registerFloors",
                        "floors",
                        "generator",
                        "priceKopecks",
                        "reviewOutcome",
                        "applicantHeard",
                        "decisionConfirmed",
                        "correctionEndsAt",
                        "explanationEndsAt",
                        // How the engine counts the turns of a loop.
                        "nrOfInstances",
                        "nrOfCompletedInstances",
                        "nrOfActiveInstances",
                        "loopCounter");
    }

    /** Through every step that a case can go. */
    private Filed wholeWay() {
        Subject association =
                Samples.association().withHeads(new Subject.Head(Subject.HEAD, "ҐЕДЗЬ", "ЄФРОСИНІЯ ЮХИМІВНА"));
        Filed filed = file(association, application());
        awaitStatus(filed, "IN_REVIEW");
        review(filed, Samples.suspend("CONTACT"));
        accepted(client.post(filed.path() + "/corrections", filed.token(), application()));
        awaitStatus(filed, "IN_REVIEW");
        review(filed, Samples.refuse("NOT_ACTIVE"));
        accepted(client.post(
                filed.path() + "/explanations", filed.token(), Samples.explanation("Я, Єфросинія Ґедзь, пояснюю.")));
        review(filed, Samples.APPROVE);
        decide(filed, Samples.CONFIRM);
        return filed;
    }

    private void everythingGoesWrong() {
        String token = client.association(Samples.association().code());
        String good = application().toString();
        ObjectNode invalid = application();
        invalid.withObject("/head").put("lastName", "Ґедзь".repeat(100));
        invalid.withObject("/contact").put("email", "frosia").put("phone", "504445566");
        List<Integer> statuses = List.of(
                        invalid.toString(),
                        good.substring(0, good.length() - 1),
                        good.replace("Ґедзь", "Ґедзь\\u0000"),
                        good.replace("Ґедзь", "Ґедзь\\ud800"),
                        good.replace("\"Юхимівна\"", "{\"Юхимівна\": 1}"),
                        good.replace("middleName", "Юхимівна"))
                .stream()
                .map(body -> client.send(client.request("/api/v1/applications")
                                .header("Authorization", "Bearer " + token)
                                .header("Idempotency-Key", UUID.randomUUID().toString())
                                .POST(BodyPublishers.ofString(body)))
                        .status())
                .toList();
        assertThat(statuses).containsExactly(422, 400, 400, 400, 400, 400);
        accepted(client.submit(token, application()));
        refused(client.submit(token, application()), 409, "ACTIVE_APPLICATION_EXISTS");

        int before = BROKER.messagesIn("letters.dead");
        ObjectNode refused = LettersContract.example("letter-refused").put("reason", "550 No such user: frosia");
        BasicProperties properties =
                new BasicProperties.Builder().type("LetterFinished").build();
        for (String news : List.of("frosia", "{\"letterId\": \"frosia\"}", refused.toString())) {
            LETTERS.send("finished.grants", properties, news);
        }
        await().until(() -> BROKER.messagesIn("letters.dead") == before + 3);

        for (Mode broken : List.of(Mode.FAULT, Mode.GARBAGE, Mode.FOREIGN)) {
            REGISTERS.edr().set(broken);
            int questions = REGISTERS.edr().requests();
            file(Samples.association(), application());
            await().until(() -> REGISTERS.edr().requests() > questions);
        }
    }

    private ObjectNode application() {
        ObjectNode application = Samples.application(today());
        application
                .withObject("/head")
                .put("lastName", "Ґедзь")
                .put("firstName", "Єфросинія")
                .put("middleName", "Юхимівна");
        application
                .withObject("/contact")
                .put("email", "frosia@osbb.example.com")
                .put("phone", "+380504445566");
        application.withObject("/building").put("address", "м. Київ, вул. Потаємна, 7");
        return application;
    }

    /** Every column of the engine that could hold a word, and does hold this one. */
    private List<String> placesInTheEngine(String word) {
        String search = db.sql("""
                        select format('select %L where exists (select from public.%I where position(%s in %s) > 0)',
                            table_name || '.' || column_name, table_name,
                            case data_type when 'bytea' then 'convert_to(:word, ''UTF8'')' else ':word' end,
                            quote_ident(column_name))
                        from information_schema.columns
                        where table_schema = 'public' and table_name like 'act\\_%'
                            and data_type in ('character varying', 'text', 'bytea')""").query(String.class).list().stream().collect(Collectors.joining(" union all "));
        return db.sql(search).param("word", word).query(String.class).list();
    }
}
