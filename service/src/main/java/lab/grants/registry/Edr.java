package lab.grants.registry;

import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import lab.grants.cases.CompanyRegistry;
import lab.grants.cases.RegistryReply;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** Two questions, one after the other: which subject has the code, and what is known about this subject. */
@Component
class Edr implements CompanyRegistry {
    private static final Logger LOG = LoggerFactory.getLogger(Edr.class);
    private static final int QUESTIONS = 2;

    private interface Question {
        String withId(UUID messageId);
    }

    private interface Reader<T> {
        T read(byte[] answer, UUID messageId) throws NoAnswer;
    }

    private final EdrProperties properties;
    private final EdrMessages messages;
    private final Gateway gateway;

    Edr(EdrProperties properties) {
        this.properties = properties;
        this.messages = new EdrMessages(properties);
        this.gateway = new Gateway(properties.answerTimeout(), properties.interval());
    }

    @Override
    public Duration longestWait() {
        return gateway.longestWait().multipliedBy(QUESTIONS);
    }

    @Override
    public synchronized RegistryReply ask(String associationCode, RequestLog log) {
        try {
            Optional<String> subject = ask(
                    EdrMessages.SEARCH,
                    id -> messages.search(id, associationCode),
                    (answer, id) -> messages.readSearch(answer, id, associationCode),
                    log);
            if (subject.isEmpty()) {
                return new RegistryReply.NotFound();
            }
            return ask(
                    EdrMessages.DETAIL,
                    id -> messages.detail(id, subject.get()),
                    (answer, id) -> messages.readDetail(answer, id, associationCode),
                    log);
        } catch (NoAnswer e) {
            return new RegistryReply.Unavailable();
        }
    }

    private <T> T ask(String operation, Question question, Reader<T> reader, RequestLog log) throws NoAnswer {
        gateway.waitForTurn();
        UUID messageId = log.asking(operation);
        try {
            T answer = reader.read(send(question.withId(messageId)), messageId);
            log.finished(messageId, null);
            return answer;
        } catch (NoAnswer e) {
            LOG.warn("The register gave no answer to {} {}: {}", operation, messageId, e.why());
            log.finished(messageId, e.why());
            throw e;
        }
    }

    /** The status is not looked at. Trembita sends its faults with 500, and the message itself says more. */
    private byte[] send(String message) throws NoAnswer {
        return gateway.send(HttpRequest.newBuilder(properties.url())
                        .header("Content-Type", "text/xml; charset=utf-8")
                        .header("SOAPAction", "\"\"")
                        .POST(BodyPublishers.ofString(message))
                        .build())
                .body();
    }
}
