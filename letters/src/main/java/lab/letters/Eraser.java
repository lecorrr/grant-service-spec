package lab.letters;

import java.time.Duration;
import java.time.InstantSource;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** After a month nobody asks what a letter said, and the case has the same words. Its address is somebody's. */
@Component
class Eraser {
    private static final Logger LOG = LoggerFactory.getLogger(Eraser.class);
    private static final Duration KEPT = Duration.ofDays(30);

    private final LetterStore letters;
    private final InstantSource clock;

    Eraser(LetterStore letters, InstantSource clock) {
        this.letters = letters;
        this.clock = clock;
    }

    @Scheduled(fixedDelay = 1, timeUnit = TimeUnit.HOURS)
    void erase() {
        int erased = letters.erase(clock.instant().minus(KEPT));
        if (erased > 0) {
            LOG.info("Erased the addresses and texts of {} letters", erased);
        }
    }
}
