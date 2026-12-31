package lab.grants.registry;

import static java.util.concurrent.TimeUnit.NANOSECONDS;
import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import lab.grants.cases.CompanyRegistry.RequestLog;
import lab.grants.cases.RegistryReply;
import lab.registers.Mode;
import lab.registers.Registers;
import lab.registers.Subject;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class EdrTest {
    private static final String CODE = "99000028";
    private static final InetSocketAddress ANY_PORT = new InetSocketAddress(InetAddress.getLoopbackAddress(), 0);

    /** Keeps what it is told as "SearchSubjects", "ok" or the failure. */
    private static final class Notes implements RequestLog {
        private final List<String> lines = new ArrayList<>();

        @Override
        public UUID asking(String operation) {
            lines.add(operation);
            return UUID.randomUUID();
        }

        @Override
        public void finished(UUID messageId, @Nullable String failure) {
            lines.add(failure == null ? "ok" : failure);
        }
    }

    private final Notes notes = new Notes();
    private final Registers registers = new Registers(
            ANY_PORT,
            TestEdr.TOKEN,
            List.of(Subject.association(CODE, "ОСББ «СОКІЛ»", "ДЕМ’ЯНЧУК", "ОЛЕНА ПЕТРІВНА")),
            List.of());
    private final Edr edr = new Edr(TestEdr.properties(registers.address().toString()));

    @AfterEach
    void stop() {
        registers.close();
    }

    @Test
    void asksTwiceAndKeepsAPauseInBetween() {
        long start = System.nanoTime();

        RegistryReply reply = edr.ask(CODE, notes);

        assertThat(Duration.ofNanos(System.nanoTime() - start)).isGreaterThanOrEqualTo(Duration.ofMillis(50));
        assertThat(reply).isInstanceOfSatisfying(RegistryReply.Found.class, found -> {
            assertThat(found.name()).isEqualTo("ОСББ «СОКІЛ»");
            assertThat(found.heads()).containsExactly(new RegistryReply.Head("ДЕМ’ЯНЧУК", "ОЛЕНА ПЕТРІВНА"));
        });
        assertThat(notes.lines).containsExactly("SearchSubjects", "ok", "SubjectDetail", "ok");
    }

    @Test
    void unknownCodeNeedsNoSecondQuestion() {
        assertThat(edr.ask("99000152", notes)).isEqualTo(new RegistryReply.NotFound());
        assertThat(notes.lines).containsExactly("SearchSubjects", "ok");
    }

    @ParameterizedTest(name = "AC-05.4 {0} is no answer")
    @EnumSource(value = Mode.class, mode = EnumSource.Mode.EXCLUDE, names = "UP")
    void brokenRegisterIsUnavailable(Mode mode) {
        registers.edr().set(mode);

        assertThat(edr.ask(CODE, notes)).isEqualTo(new RegistryReply.Unavailable());

        String why = switch (mode) {
            case FAULT -> "fault Server.ServerProxy.ServiceFailed.HttpError";
            case SILENT -> "no answer in time";
            case GARBAGE -> "not XML";
            case FOREIGN -> "answers another message";
            case UP -> "";
        };
        assertThat(notes.lines).containsExactly("SearchSubjects", why);
    }

    @Test
    void closedPortIsUnavailable() {
        registers.close();

        assertThat(edr.ask(CODE, notes)).isEqualTo(new RegistryReply.Unavailable());
        assertThat(notes.lines).containsExactly("SearchSubjects", "no connection");
    }

    @Test
    void bodyThatNeverEndsIsUnavailable() throws IOException {
        try (AutoCloseableServer server = new AutoCloseableServer(1_000_000)) {
            long start = System.nanoTime();

            assertThat(edrAt(server).ask(CODE, notes)).isEqualTo(new RegistryReply.Unavailable());

            assertThat(NANOSECONDS.toMillis(System.nanoTime() - start)).isLessThan(5_000);
            assertThat(notes.lines).containsExactly("SearchSubjects", "no answer in time");
        }
    }

    @Test
    void endlessAnswerIsNotReadToTheEnd() throws IOException {
        try (AutoCloseableServer server = new AutoCloseableServer(6 * 1024 * 1024)) {
            assertThat(edrAt(server).ask(CODE, notes)).isEqualTo(new RegistryReply.Unavailable());
            assertThat(notes.lines).containsExactly("SearchSubjects", "too long");
        }
    }

    private static Edr edrAt(AutoCloseableServer server) {
        return new Edr(TestEdr.properties("http://127.0.0.1:" + server.port() + "/"));
    }

    /** Promises ten megabytes, sends some of them and then nothing more. */
    private static final class AutoCloseableServer implements AutoCloseable {
        private final HttpServer server = HttpServer.create(ANY_PORT, 0);

        AutoCloseableServer(int sent) throws IOException {
            server.createContext("/", exchange -> {
                exchange.sendResponseHeaders(200, 10L * 1024 * 1024);
                exchange.getResponseBody().write(new byte[sent]);
                exchange.getResponseBody().flush();
            });
            server.start();
        }

        int port() {
            return server.getAddress().getPort();
        }

        @Override
        public void close() {
            server.stop(0);
        }
    }
}
