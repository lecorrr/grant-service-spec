package lab.grants.registry;

import java.io.IOException;
import java.io.InputStream;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.time.Duration;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * The way to one register, through the agency's own security server. It is used by one thread, so the limit of the
 * register's owner is a pause between two questions.
 */
final class Gateway {
    /** The longest answer that makes sense: an association with thousands of founders. */
    private static final int LONGEST_ANSWER = 5 * 1024 * 1024;

    private final HttpClient http =
            HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();
    private final Duration answerTimeout;
    private final Duration interval;
    private long lastQuestion;

    /**
     * @param answerTimeout for the whole answer, not for its first byte
     * @param interval how long after a question the next one may go out
     */
    Gateway(Duration answerTimeout, Duration interval) {
        this.answerTimeout = answerTimeout;
        this.interval = interval;
        this.lastQuestion = System.nanoTime() - interval.toNanos();
    }

    /** After this long one question has been asked, and answered or not. */
    Duration longestWait() {
        return interval.plus(answerTimeout);
    }

    void waitForTurn() {
        long early = interval.toNanos() - (System.nanoTime() - lastQuestion);
        try {
            TimeUnit.NANOSECONDS.sleep(early);
        } catch (InterruptedException e) {
            throw stopped(e);
        }
        lastQuestion = System.nanoTime();
    }

    /** HttpRequest has a timeout as well, but it ends when the headers have come. A body can take forever. */
    Answer send(HttpRequest question) throws NoAnswer {
        FutureTask<Answer> exchange = new FutureTask<>(() -> exchange(question));
        Thread.ofVirtual().name("registry").start(exchange);
        try {
            return exchange.get(answerTimeout.toNanos(), TimeUnit.NANOSECONDS);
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

    private Answer exchange(HttpRequest question) throws IOException, InterruptedException {
        HttpResponse<InputStream> answer = http.send(question, BodyHandlers.ofInputStream());
        try (InputStream body = answer.body()) {
            byte[] content = body.readNBytes(LONGEST_ANSWER + 1);
            if (content.length > LONGEST_ANSWER) {
                throw new AnswerTooLong();
            }
            return new Answer(answer.statusCode(), content);
        }
    }

    /** The check stays unfinished in the database, and after the start the process asks again. */
    private static IllegalStateException stopped(InterruptedException e) {
        Thread.currentThread().interrupt();
        return new IllegalStateException("The service stops, the question to the register is abandoned", e);
    }

    /** Nobody compares two of them, so the array does no harm. */
    @SuppressWarnings("ArrayRecordComponent")
    record Answer(int status, byte[] body) {}

    private static final class AnswerTooLong extends IOException {
        private static final long serialVersionUID = 1;
    }
}
