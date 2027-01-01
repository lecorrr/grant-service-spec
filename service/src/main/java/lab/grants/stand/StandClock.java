package lab.grants.stand;

import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import org.operaton.bpm.engine.impl.util.ClockUtil;

/** Begins where it is told to, goes as fast as any other, can be moved forward, and takes the process engine along. */
public final class StandClock implements InstantSource {
    private volatile Duration ahead;

    StandClock(Instant beginning) {
        ahead = Duration.between(Instant.now(), beginning);
        moveTheEngine();
    }

    public synchronized void forward(Duration by) {
        if (by.isNegative()) {
            throw new IllegalArgumentException("Time does not go back: " + by);
        }
        ahead = ahead.plus(by);
        moveTheEngine();
    }

    @Override
    public Instant instant() {
        return Instant.now().plus(ahead);
    }

    private void moveTheEngine() {
        ClockUtil.offset(ahead.toMillis());
    }
}
