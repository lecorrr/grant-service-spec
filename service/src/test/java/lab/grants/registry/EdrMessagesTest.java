package lab.grants.registry;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import lab.grants.cases.RegistryReply;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** The examples of analysis/integrations are what the code really sends and reads. */
class EdrMessagesTest {
    private static final Path EXAMPLES = Path.of("../analysis/integrations/examples");
    private static final UUID SEARCH_ID = UUID.fromString("4f1c7f0a-3c1e-4e0e-9a55-5f2f6f0f3a01");
    private static final UUID DETAIL_ID = UUID.fromString("4f1c7f0a-3c1e-4e0e-9a55-5f2f6f0f3a02");
    private static final String CODE = "99000028";

    private final EdrMessages messages = new EdrMessages(TestEdr.properties("http://127.0.0.1:1/"));

    @Test
    void questionsAreTheExamples() throws IOException {
        assertThat(withoutLayout(messages.search(SEARCH_ID, CODE)))
                .isEqualTo(withoutLayout(example("search-subjects-request.xml")));
        assertThat(withoutLayout(messages.detail(DETAIL_ID, "5000028")))
                .isEqualTo(withoutLayout(example("subject-detail-request.xml")));
    }

    @Test
    void searchGivesTheKeyOfTheSubject() throws Exception {
        assertThat(messages.readSearch(bytes(example("search-subjects-response.xml")), SEARCH_ID, CODE))
                .contains("5000028");
    }

    @Test
    void searchWithoutSubjectsMeansThatThereIsNone() throws Exception {
        String empty =
                example("search-subjects-response.xml").replaceAll("(?s)<tns:SubjectInfo>.*</tns:SubjectInfo>", "");

        assertThat(messages.readSearch(bytes(empty), SEARCH_ID, CODE)).isEmpty();
    }

    @Test
    @DisplayName("AC-04.3 Signatories are not heads")
    void detailGivesOnlyTheHeads() throws Exception {
        assertThat(messages.readDetail(bytes(example("subject-detail-response.xml")), DETAIL_ID, CODE))
                .isEqualTo(new RegistryReply.Found(
                        "ОСББ «СОКІЛ»",
                        1,
                        "зареєстровано",
                        "855",
                        "ОБ'ЄДНАННЯ СПІВВЛАСНИКІВ БАГАТОКВАРТИРНОГО БУДИНКУ",
                        List.of(new RegistryReply.Head("ДЕМ’ЯНЧУК", "ОЛЕНА ПЕТРІВНА"))));
    }

    @Test
    void faultIsNoAnswerAndItsCodeIsKept() throws IOException {
        byte[] fault = bytes(example("fault.xml"));

        assertThatThrownBy(() -> messages.readSearch(fault, SEARCH_ID, CODE))
                .isInstanceOf(NoAnswer.class)
                .hasMessage("fault Server.ServerProxy.ServiceFailed.HttpError");
    }

    @ParameterizedTest(name = "AC-05.4 Not an answer: {0}")
    @CsvSource(
            delimiter = '|',
            quoteCharacter = '`',
            value = {
                "no state           | <tns:state>1</tns:state>            |                                  | no state",
                "state in words     | <tns:state>1</tns:state>            | <tns:state>діє</tns:state>       | state is not a number",
                "no legal form      | <tns:olf_code>855</tns:olf_code>    |                                  | no olf_code",
                "empty legal form   | <tns:olf_code>855</tns:olf_code>    | <tns:olf_code> </tns:olf_code>   | no olf_code",
                "another code       | <tns:code>99000028</tns:code>       | <tns:code>99000034</tns:code>    | answers about another code",
                "another message    | 6f0f3a02</xroad:id>                 | 6f0f3a09</xroad:id>              | answers another message",
                "renamed heads      | tns:heads>                          | tns:managers>                    | no heads",
                "another operation  | tns:SubjectDetailResponse           | tns:OtherResponse                | no SubjectDetailResponse",
                "errors             | <tns:Subject>                       | <tns:errors/><tns:Subject>       | the register refused",
                "cut off            | </soap11env:Envelope>               |                                  | not XML",
            })
    void unclearAnswerIsNoAnswer(String name, String part, String replacement, String why) throws IOException {
        String good = example("subject-detail-response.xml");
        String bad = good.replace(part, replacement == null ? "" : replacement);
        assertThat(bad).isNotEqualTo(good);

        assertThatThrownBy(() -> messages.readDetail(bytes(bad), DETAIL_ID, CODE))
                .isInstanceOf(NoAnswer.class)
                .hasMessage(why);
    }

    @Test
    @DisplayName("AC-05.4 An answer about another association is not \"not found\"")
    void searchAnswersAboutTheCodeInQuestion() throws IOException {
        byte[] answer = bytes(example("search-subjects-response.xml"));

        assertThatThrownBy(() -> messages.readSearch(answer, SEARCH_ID, "99000034"))
                .isInstanceOf(NoAnswer.class)
                .hasMessage("answers about another code");
    }

    @Test
    void documentTypeIsRefused() {
        String attack = """
                <?xml version="1.0"?>
                <!DOCTYPE e [<!ENTITY secret SYSTEM "file:///etc/hostname">]>
                <e>&secret;</e>""";

        assertThatThrownBy(() -> messages.readSearch(bytes(attack), SEARCH_ID, CODE))
                .isInstanceOf(NoAnswer.class)
                .hasMessage("not XML");
    }

    @Test
    void valuesCannotBreakOutOfTheirElement() {
        assertThat(messages.detail(DETAIL_ID, "1</edr:id><edr:id>2&"))
                .contains("<edr:id>1&lt;/edr:id>&lt;edr:id>2&amp;</edr:id>");
    }

    private static String example(String name) throws IOException {
        return Files.readString(EXAMPLES.resolve(name));
    }

    private static byte[] bytes(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    private static String withoutLayout(String xml) {
        return xml.replaceAll(">\\s+<", "><").strip();
    }
}
