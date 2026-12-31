package lab.letters;

import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lab.letters.Events.Outcome;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Takes the letters to the mail server, one after the other and with a pause between them: two thousand at once look like
 * spam. A letter that the server puts off goes behind the others.
 */
@Component
class Courier {
    private static final Logger LOG = LoggerFactory.getLogger(Courier.class);
    /** The longest conversation takes six minutes. */
    private static final Duration LEASE = Duration.ofMinutes(10);

    private static final Duration SHORTEST_PAUSE = Duration.ofMinutes(1);
    private static final Duration LONGEST_PAUSE = Duration.ofMinutes(30);
    private static final Duration PATIENCE = Duration.ofDays(3);
    /** The words after them may quote the address. They are in the table and stay out of the log. */
    private static final Pattern CODES = Pattern.compile("^\\d{3}([ -]\\d\\.\\d+\\.\\d+)?");

    private final LetterStore letters;
    private final MailServer mailServer;
    private final InstantSource clock;
    /** Only while the server takes no letters at all. */
    private @Nullable Instant quietUntil;

    Courier(LetterStore letters, MailServer mailServer, InstantSource clock) {
        this.letters = letters;
        this.mailServer = mailServer;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${letters.pace}")
    void sendNext() {
        if (quietUntil == null || !clock.instant().isBefore(quietUntil)) {
            letters.takeNext(LEASE).ifPresent(this::send);
        }
    }

    private void send(Letter letter) {
        switch (mailServer.send(letter)) {
            case Answer.Accepted() -> finish(letter, Outcome.ACCEPTED, null);
            case Answer.Refused(String reason) -> finish(letter, Outcome.REFUSED, reason);
            case Answer.Later(String reason) -> {
                if (letter.receivedAt().isBefore(tooOld())) {
                    finish(letter, Outcome.GIVEN_UP, reason);
                } else {
                    letters.putOff(letter, letter.delays() + 1, pause(letter.delays()), reason);
                    LOG.info("Letter {} waits: {}", letter.id(), codes(reason));
                }
            }
            case Answer.Away(String reason) -> {
                away(letter, reason);
                return;
            }
        }
        if (quietUntil != null) {
            LOG.info("The mail server takes letters again");
            quietUntil = null;
        }
    }

    private void finish(Letter letter, Outcome outcome, @Nullable String reason) {
        letters.finish(letter, outcome, reason);
        LOG.info("Letter {}: {}{}", letter.id(), outcome, reason == null ? "" : ", " + codes(reason));
    }

    private void away(Letter letter, String reason) {
        if (quietUntil == null) {
            LOG.warn("The mail server takes no letters: {}", codes(reason));
        }
        quietUntil = clock.instant().plus(SHORTEST_PAUSE);
        letters.putOff(letter, letter.delays(), SHORTEST_PAUSE, reason);
        int givenUp = letters.giveUp(tooOld(), reason);
        if (givenUp > 0) {
            LOG.warn("Given up after three days: {} letters", givenUp);
        }
    }

    private Instant tooOld() {
        return clock.instant().minus(PATIENCE);
    }

    static Duration pause(int delays) {
        Duration pause = SHORTEST_PAUSE.multipliedBy(1L << Math.min(delays, 10));
        return pause.compareTo(LONGEST_PAUSE) < 0 ? pause : LONGEST_PAUSE;
    }

    private static String codes(String reason) {
        Matcher codes = CODES.matcher(reason);
        return codes.find() ? codes.group() : reason;
    }
}
