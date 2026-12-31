package lab.testkit;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/** A service or its migration as a process of its own, as on the stand. */
public final class OwnProcess implements AutoCloseable {
    private final Process process;
    private final Path log;

    private OwnProcess(Process process, Path log) {
        this.process = process;
        this.log = log;
    }

    public static OwnProcess start(Class<?> program, Map<String, String> settings) {
        List<String> command = new ArrayList<>(List.of(
                Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                // It lives for seconds, too short for the big compiler to pay off.
                "-XX:TieredStopAtLevel=1",
                "-XX:+UseSerialGC",
                "-cp",
                System.getProperty("java.class.path"),
                program.getName()));
        settings.forEach((name, value) -> command.add("--" + name + "=" + value));
        try {
            Path log = Files.createTempFile(Path.of("target"), program.getSimpleName() + "-", ".log");
            Process process = new ProcessBuilder(command)
                    .redirectErrorStream(true)
                    .redirectOutput(log.toFile())
                    .start();
            return new OwnProcess(process, log);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public boolean isAlive() {
        return process.isAlive();
    }

    /** Waits until it ends by itself. */
    public int exitValue() {
        return process.onExit().orTimeout(1, TimeUnit.MINUTES).join().exitValue();
    }

    public String log() {
        try {
            return Files.readString(log);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Asks it to end, as Docker does. */
    public void stop() {
        process.destroy();
    }

    /** Like a power cut: it can do nothing more. */
    @Override
    public void close() {
        process.destroyForcibly().onExit().join();
    }
}
