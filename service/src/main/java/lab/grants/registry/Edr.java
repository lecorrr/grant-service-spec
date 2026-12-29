package lab.grants.registry;

import java.io.IOException;
import java.io.InputStream;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse.BodyHandlers;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import lab.grants.cases.CompanyRegistry;
import lab.grants.cases.RegistryReply;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Two questions, one after the other: which subject has the code, and what is known about this subject. It is used by
 * one thread, so the limit of the register's owner is a pause between two questions.
 */
@Component
class Edr implements CompanyRegistry {
    private static final Logger LOG = LoggerFactory.getLogger(Edr.class);
    /** The longest answer that makes sense: thousands of founders. */
    private static final int LONGEST_ANSWER = 5 * 1024 * 1024;

    private static final int QUESTIONS = 2;

    private interface Question {
        String withId(UUID messageId);
    }

    private interface Reader<T> {
        T read(byte[] answer, UUID messageId) throws NoAnswer;
    }

    private final EdrProperties properties;
    private final EdrMessages messages;
    private final HttpClient http;
    private long lastQuestion;

    Edr(EdrProperties properties) {
        this.properties = properties;
        this.messages = new EdrMessages(properties);
        this.http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();
        this.lastQuestion = System.nanoTime() - properties.interval().toNanos();
    }

    @Override
    public Duration longestWait() {
        return properties.interval().plus(properties.answerTimeout()).multipliedBy(QUESTIONS);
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
        waitForTurn();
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

    private void waitForTurn() {
        long early = properties.interval().toNanos() - (System.nanoTime() - lastQuestion);
        try {
            TimeUnit.NANOSECONDS.sleep(early);
        } catch (InterruptedException e) {
            throw stopped(e);
        }
        lastQuestion = System.nanoTime();
    }

    /** HttpRequest has a timeout as well, but it ends when the headers have come. A body can take forever. */
    private byte[] send(String message) throws NoAnswer {
        FutureTask<byte[]> exchange = new FutureTask<>(() -> exchange(message));
        Thread.ofVirtual().name("edr").start(exchange);
        try {
            return exchange.get(properties.answerTimeout().toNanos(), TimeUnit.NANOSECONDS);
        } catch (TimeoutException e) {
            throw new NoAnswer("no answer in time");
        } catch (ExecutionException e) {
            throw new NoAnswer(e.getCause() instanceof AnswerTooLong ? "too long" : "no connection");
        } catch (InterruptedException e) {
            throw stopped(e);
        } finally {
            exchange.cancel(true);
        }
    }

    /** The status is not looked at. Trembita sends its faults with 500, and the message itself says more. */
    private byte[] exchange(String message) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(properties.url())
                .header("Content-Type", "text/xml; charset=utf-8")
                .header("SOAPAction", "\"\"")
                .POST(BodyPublishers.ofString(message))
                .build();
        try (InputStream body = http.send(request, BodyHandlers.ofInputStream()).body()) {
            byte[] answer = body.readNBytes(LONGEST_ANSWER + 1);
            if (answer.length > LONGEST_ANSWER) {
                throw new AnswerTooLong();
            }
            return answer;
        }
    }

    /** The check stays unfinished in the database, and after the start the process asks again. */
    private static IllegalStateException stopped(InterruptedException e) {
        Thread.currentThread().interrupt();
        return new IllegalStateException("The service stops, the question to the register is abandoned", e);
    }

    private static final class AnswerTooLong extends IOException {
        private static final long serialVersionUID = 1;
    }
}
