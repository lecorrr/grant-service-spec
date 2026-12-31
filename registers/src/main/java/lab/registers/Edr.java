package lab.registers;

import static lab.registers.Xml.escape;

import com.sun.net.httpserver.HttpExchange;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import lab.registers.Subject.Head;
import org.w3c.dom.Document;
import org.xml.sax.SAXException;

/** Answers SearchSubjects and SubjectDetail as analysis/integrations/edr.md describes them. */
public final class Edr extends Register {
    private static final String EDR = "http://nais.gov.ua/api/sevdeir/EDR";
    private static final String XROAD = "http://x-road.eu/xsd/xroad.xsd";
    private static final String SERVICE = "SEVDEIR-TEST/GOV/00015622/2_MJU_EDR_prod/";

    private final Map<String, Subject> subjects = new ConcurrentHashMap<>();
    private final String token;

    Edr(String token, List<Subject> subjects) {
        this.token = token;
        subjects.forEach(this::put);
    }

    public void put(Subject subject) {
        subjects.put(subject.code(), subject);
    }

    @Override
    Reply answer(HttpExchange question) throws IOException {
        return soap(200, answer(question.getRequestBody().readAllBytes()));
    }

    @Override
    Reply fault() {
        return soap(
                500,
                fault(
                        "Server.ServerProxy.ServiceFailed.HttpError",
                        "Server responded with error 503: Service Unavailable"));
    }

    @Override
    Reply foreign() {
        return soap(200, envelope(UUID.randomUUID().toString(), response("SearchSubjects", "<tns:SubjectList/>")));
    }

    private static Reply soap(int status, String message) {
        return new Reply(status, "text/xml", message);
    }

    private String answer(byte[] message) throws IOException {
        Document request;
        try {
            request = Xml.parse(message);
        } catch (SAXException e) {
            return fault("Client.InvalidXml", "The message is not XML");
        }
        String id = Xml.text(request, XROAD, "id");
        String client = Xml.path(request, XROAD, "client");
        if (id.isEmpty()
                || client.isEmpty()
                || Xml.text(request, XROAD, "userId").isEmpty()) {
            return fault("Client.MissingHeaderField", "Required header field is missing: id, client or userId");
        }
        if (!Xml.text(request, XROAD, "protocolVersion").equals("4.0")) {
            return fault("Client.InvalidProtocolVersion", "Protocol version 4.0 is expected");
        }
        String service = Xml.path(request, XROAD, "service");
        if (!service.startsWith(SERVICE)) {
            return fault("Server.ServerProxy.UnknownService", "Unknown service: " + service);
        }
        String operation = service.substring(SERVICE.length());
        if (!Xml.text(request, EDR, "AuthorizationToken").equals(token)) {
            return envelope(
                    id,
                    response(
                            operation,
                            "<tns:errors><tns:error><tns:code>401</tns:code>"
                                    + "<tns:message>Невідомий токен</tns:message></tns:error></tns:errors>"));
        }
        return switch (operation) {
            case "SearchSubjects" -> envelope(id, response(operation, found(Xml.text(request, EDR, "code"))));
            case "SubjectDetail" -> envelope(id, response(operation, detail(Xml.text(request, EDR, "id"))));
            default -> fault("Server.ServerProxy.UnknownService", "Unknown service: " + service);
        };
    }

    private String found(String code) {
        Subject subject = subjects.get(code);
        if (subject == null) {
            return "<tns:SubjectList/>";
        }
        return """
                <tns:SubjectList><tns:SubjectInfo>
                <tns:state>%d</tns:state><tns:state_text>%s</tns:state_text><tns:name>%s</tns:name>
                <tns:url>http://zqedr-api.nais.gov.ua/1.0/subjects/%s</tns:url>
                <tns:code>%s</tns:code><tns:id>%s</tns:id>
                </tns:SubjectInfo></tns:SubjectList>""".formatted(
                        subject.state(),
                        escape(subject.stateText()),
                        escape(subject.name()),
                        subject.id(),
                        subject.code(),
                        subject.id());
    }

    private String detail(String id) {
        return subjects.values().stream()
                .filter(subject -> subject.id().equals(id))
                .findFirst()
                .map(Edr::detail)
                .orElse("<tns:errors><tns:error><tns:code>404</tns:code></tns:error></tns:errors>");
    }

    private static String detail(Subject subject) {
        String heads = subject.heads().stream().map(Edr::head).collect(Collectors.joining());
        return """
                <tns:Subject>
                <tns:state>%d</tns:state><tns:heads>%s</tns:heads><tns:state_text>%s</tns:state_text>
                <tns:id>%s</tns:id><tns:olf_name>%s</tns:olf_name><tns:olf_code>%s</tns:olf_code>
                <tns:names><tns:display>%s</tns:display></tns:names><tns:code>%s</tns:code>
                </tns:Subject>""".formatted(
                        subject.state(),
                        heads,
                        escape(subject.stateText()),
                        subject.id(),
                        escape(subject.formName()),
                        subject.formCode(),
                        escape(subject.name()),
                        subject.code());
    }

    private static String head(Head head) {
        return """
                <tns:head><tns:role>%d</tns:role><tns:first_middle_name>%s</tns:first_middle_name>
                <tns:last_name>%s</tns:last_name><tns:role_text>%s</tns:role_text></tns:head>""".formatted(head.role(), escape(head.firstMiddleName()), escape(head.lastName()), head.roleText());
    }

    private static String response(String operation, String content) {
        return "<tns:%1$sResponse>%2$s</tns:%1$sResponse>".formatted(operation, content);
    }

    private static String envelope(String id, String body) {
        return """
                <?xml version="1.0" encoding="UTF-8"?>
                <soap11env:Envelope xmlns:soap11env="http://schemas.xmlsoap.org/soap/envelope/" \
                xmlns:tns="%s" xmlns:xroad="%s">
                <soap11env:Header><xroad:protocolVersion>4.0</xroad:protocolVersion><xroad:id>%s</xroad:id></soap11env:Header>
                <soap11env:Body>%s</soap11env:Body>
                </soap11env:Envelope>""".formatted(EDR, XROAD, escape(id), body);
    }

    private static String fault(String code, String text) {
        return """
                <?xml version="1.0" encoding="UTF-8"?>
                <SOAP-ENV:Envelope xmlns:SOAP-ENV="http://schemas.xmlsoap.org/soap/envelope/" xmlns:xroad="%s">
                <SOAP-ENV:Body><SOAP-ENV:Fault>
                <faultcode>%s</faultcode><faultstring>%s</faultstring><faultactor/>
                <detail><xroad:faultDetail>%s</xroad:faultDetail></detail>
                </SOAP-ENV:Fault></SOAP-ENV:Body>
                </SOAP-ENV:Envelope>""".formatted(XROAD, code, escape(text), UUID.randomUUID());
    }
}
