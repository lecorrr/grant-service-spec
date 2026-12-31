package lab.registers;

import com.sun.net.httpserver.HttpExchange;
import java.io.IOException;
import java.util.concurrent.atomic.AtomicInteger;

/** One register over HTTP. It answers until it is told to break. */
public abstract sealed class Register permits Edr, Buildings {
    private static final Reply GARBAGE =
            new Reply(200, "text/html", "<html><body>Ведуться технічні роботи<br></body></html>");

    private final AtomicInteger requests = new AtomicInteger();
    private volatile Mode mode = Mode.UP;

    abstract Reply answer(HttpExchange question) throws IOException;

    /** What Trembita says when the register behind it does not answer. */
    abstract Reply fault();

    /** A right answer to somebody else's question. */
    abstract Reply foreign();

    public final void set(Mode next) {
        mode = next;
    }

    /** How many questions came in, answered or not. */
    public final int requests() {
        return requests.get();
    }

    final void take(HttpExchange question) throws IOException {
        requests.incrementAndGet();
        switch (mode) {
            case UP -> answer(question).send(question);
            case FAULT -> fault().send(question);
            // Neither answered nor closed: the client's own time limit has to end it.
            case SILENT -> question.getRequestBody().readAllBytes();
            case GARBAGE -> GARBAGE.send(question);
            case FOREIGN -> foreign().send(question);
        }
    }
}
