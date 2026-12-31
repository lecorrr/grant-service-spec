package lab.grants.letters;

import lab.broker.EventPublisher;
import lab.broker.EventPublisher.Receipt;
import lab.grants.cases.Letter;
import lab.grants.cases.Letters;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Hands the letters over to the broker, one after the other, and notes each one that the broker has on its disk. If the
 * service dies before the note, the letter goes a second time, and the letters service knows its number.
 */
@Component
class OutboxPublisher {
    private static final int BATCH = 100;

    private final Letters letters;
    private final EventPublisher broker;

    OutboxPublisher(Letters letters, EventPublisher broker) {
        this.letters = letters;
        this.broker = broker;
    }

    @Scheduled(fixedDelayString = "${grants.letters.poll}")
    void handOver() throws InterruptedException {
        for (Letter letter : letters.toHandOver(BATCH)) {
            Events.LetterRequested request = new Events.LetterRequested(
                    letter.id(), letter.requestedAt(), letter.to(), letter.subject(), letter.text());
            if (broker.publish(Events.EXCHANGE, Events.REQUESTED, request) != Receipt.ON_DISK) {
                // The next ones would fare no better.
                return;
            }
            letters.handedOver(letter.id());
        }
    }
}
