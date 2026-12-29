package lab.grants.stand;

import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import org.operaton.bpm.engine.impl.util.ClockUtil;

/** Runs ahead of the real time by as much as somebody asked for, and takes the process engine along. */
public final class StandClock implements InstantSource {
    private volatile Duration ahead = Duration.ZERO;

    public synchronized void forward(Duration by) {
        if (by.isNegative()) {
            throw new IllegalArgumentException("Time does not go back: " + by);
        }
        ahead = ahead.plus(by);
        ClockUtil.offset(ahead.toMillis());
    }

    @Override
    public Instant instant() {
        return Instant.now().plus(ahead);
    }
}
