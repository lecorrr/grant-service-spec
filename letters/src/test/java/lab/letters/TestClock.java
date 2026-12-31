package lab.letters;

import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;

/** Runs ahead of the real time by as much as the tests have asked for. */
final class TestClock implements InstantSource {
    private volatile Duration ahead = Duration.ZERO;

    synchronized void forward(Duration by) {
        ahead = ahead.plus(by);
    }

    @Override
    public Instant instant() {
        return Instant.now().plus(ahead);
    }
}
