package lab.grants.registry;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.IntStream;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import lab.grants.cases.RegistryReply;
import lab.grants.registry.EdrProperties.Subsystem;
import org.jspecify.annotations.Nullable;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.SAXException;

/**
 * Writes the questions and reads the answers. An answer that lacks anything the decision rests on is no answer: it must
 * never look like an association that does not exist, or that has no head.
 */
final class EdrMessages {
    static final String SEARCH = "SearchSubjects";
    static final String DETAIL = "SubjectDetail";

    private static final String SOAP = "http://schemas.xmlsoap.org/soap/envelope/";
    private static final String EDR = "http://nais.gov.ua/api/sevdeir/EDR";
    private static final String XROAD = "http://x-road.eu/xsd/xroad.xsd";
    private static final String USER = "grant-service";
    private static final String HEAD = "3";
    private static final int LONGEST_FAULT_CODE = 100;

    private final EdrProperties properties;
    private final DocumentBuilderFactory parsers = safeParsers();

    EdrMessages(EdrProperties properties) {
        this.properties = properties;
    }

    String search(UUID messageId, String associationCode) {
        return message(messageId, SEARCH, "code", associationCode);
    }

    String detail(UUID messageId, String subjectId) {
        return message(messageId, DETAIL, "id", subjectId);
    }

    /** The register's own key of the association, or nothing if the register does not know the code. */
    Optional<String> readSearch(byte[] answer, UUID messageId, String associationCode) throws NoAnswer {
        Element list = required(response(answer, messageId, SEARCH), "SubjectList");
        List<Element> subjects = children(list, "SubjectInfo");
        if (subjects.isEmpty()) {
            return Optional.empty();
        }
        if (subjects.size() > 1 || !text(subjects.getFirst(), "code").equals(associationCode)) {
            throw new NoAnswer("answers about another code");
        }
        return Optional.of(text(subjects.getFirst(), "id"));
    }

    RegistryReply.Found readDetail(byte[] answer, UUID messageId, String associationCode) throws NoAnswer {
        Element subject = required(response(answer, messageId, DETAIL), "Subject");
        if (!text(subject, "code").equals(associationCode)) {
            throw new NoAnswer("answers about another code");
        }
        List<RegistryReply.Head> heads = children(required(subject, "heads"), "head").stream()
                .filter(head -> optionalText(head, "role").equals(HEAD))
                .map(head -> new RegistryReply.Head(
                        optionalText(head, "last_name"), optionalText(head, "first_middle_name")))
                .toList();
        return new RegistryReply.Found(
                text(required(subject, "names"), "display"),
                number(subject, "state"),
                text(subject, "state_text"),
                text(subject, "olf_code"),
                text(subject, "olf_name"),
                heads);
    }

    private String message(UUID messageId, String operation, String argument, String value) {
        return """
                <?xml version="1.0" encoding="UTF-8"?>
                <soapenv:Envelope xmlns:soapenv="%s" xmlns:edr="%s" xmlns:xro="%s" \
                xmlns:iden="http://x-road.eu/xsd/identifiers">
                  <soapenv:Header>
                    <edr:AuthorizationToken>%s</edr:AuthorizationToken>
                    <xro:protocolVersion>4.0</xro:protocolVersion>
                    <xro:id>%s</xro:id>
                    <xro:userId>%s</xro:userId>
                    <xro:service iden:objectType="SERVICE">%s<iden:serviceCode>%s</iden:serviceCode></xro:service>
                    <xro:client iden:objectType="SUBSYSTEM">%s</xro:client>
                  </soapenv:Header>
                  <soapenv:Body>
                    <edr:%s><edr:%s>%s</edr:%s></edr:%s>
                  </soapenv:Body>
                </soapenv:Envelope>
                """.formatted(
                        SOAP,
                        EDR,
                        XROAD,
                        escaped(properties.token()),
                        messageId,
                        USER,
                        address(properties.service()),
                        operation,
                        address(properties.client()),
                        operation,
                        argument,
                        escaped(value),
                        argument,
                        operation);
    }

    private static String address(Subsystem subsystem) {
        return "<iden:xRoadInstance>%s</iden:xRoadInstance><iden:memberClass>%s</iden:memberClass>"
                        .formatted(escaped(subsystem.instance()), escaped(subsystem.memberClass()))
                + "<iden:memberCode>%s</iden:memberCode><iden:subsystemCode>%s</iden:subsystemCode>"
                        .formatted(escaped(subsystem.memberCode()), escaped(subsystem.subsystemCode()));
    }

    private static String escaped(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;");
    }

    /** What the operation answers with, once it is certain that it is an answer to this very message. */
    private Element response(byte[] answer, UUID messageId, String operation) throws NoAnswer {
        Document document = parse(answer);
        Element body = first(document, SOAP, "Body");
        if (body == null) {
            throw new NoAnswer("not a SOAP message");
        }
        Element fault = first(document, SOAP, "Fault");
        if (fault != null) {
            throw new NoAnswer("fault " + faultCode(fault));
        }
        Element id = first(document, XROAD, "id");
        if (id == null || !id.getTextContent().strip().equals(messageId.toString())) {
            throw new NoAnswer("answers another message");
        }
        Element response = first(document, EDR, operation + "Response");
        if (response == null) {
            throw new NoAnswer("no " + operation + "Response");
        }
        if (!children(response, "errors").isEmpty()) {
            throw new NoAnswer("the register refused");
        }
        return response;
    }

    private Document parse(byte[] answer) throws NoAnswer {
        try {
            DocumentBuilder parser = parsers.newDocumentBuilder();
            // Without it every bad answer would be printed to the console.
            parser.setErrorHandler(null);
            return parser.parse(new ByteArrayInputStream(answer));
        } catch (SAXException e) {
            throw new NoAnswer("not XML");
        } catch (IOException | ParserConfigurationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** A document type could make the parser read files or fill the memory. SOAP has no use for one. */
    private static DocumentBuilderFactory safeParsers() {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        try {
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        } catch (ParserConfigurationException e) {
            throw new IllegalStateException(e);
        }
        return factory;
    }

    private static String faultCode(Element fault) {
        String code = IntStream.range(0, fault.getChildNodes().getLength())
                .mapToObj(fault.getChildNodes()::item)
                .filter(node -> "faultcode".equals(node.getNodeName()))
                .map(node -> node.getTextContent().strip())
                .findFirst()
                .orElse("without a code");
        return code.substring(0, Math.min(code.length(), LONGEST_FAULT_CODE));
    }

    private static @Nullable Element first(Document document, String namespace, String name) {
        return (Element) document.getElementsByTagNameNS(namespace, name).item(0);
    }

    private static List<Element> children(Element parent, String name) {
        NodeList nodes = parent.getChildNodes();
        return IntStream.range(0, nodes.getLength())
                .mapToObj(nodes::item)
                .filter(node -> node.getNodeType() == Node.ELEMENT_NODE
                        && EDR.equals(node.getNamespaceURI())
                        && name.equals(node.getLocalName()))
                .map(Element.class::cast)
                .toList();
    }

    private static Element required(Element parent, String name) throws NoAnswer {
        List<Element> found = children(parent, name);
        if (found.isEmpty()) {
            throw new NoAnswer("no " + name);
        }
        return found.getFirst();
    }

    private static String text(Element parent, String name) throws NoAnswer {
        String text = optionalText(parent, name);
        if (text.isEmpty()) {
            throw new NoAnswer("no " + name);
        }
        return text;
    }

    private static String optionalText(Element parent, String name) {
        return children(parent, name).stream()
                .findFirst()
                .map(element -> element.getTextContent().strip())
                .orElse("");
    }

    private static int number(Element parent, String name) throws NoAnswer {
        try {
            return Integer.parseInt(text(parent, name));
        } catch (NumberFormatException e) {
            throw new NoAnswer(name + " is not a number");
        }
    }
}
