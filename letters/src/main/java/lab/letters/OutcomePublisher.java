package lab.letters;

import lab.broker.EventPublisher;
import lab.broker.EventPublisher.Receipt;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Tells the programs how their letters ended. If the service dies between the broker's receipt and its own note, a program
 * hears the same twice.
 */
@Component
class OutcomePublisher {
    private static final int BATCH = 100;

    private final LetterStore letters;
    private final EventPublisher broker;

    OutcomePublisher(LetterStore letters, EventPublisher broker) {
        this.letters = letters;
        this.broker = broker;
    }

    @Scheduled(fixedDelayString = "${letters.poll}")
    void report() throws InterruptedException {
        for (LetterStore.News news : letters.toReport(BATCH)) {
            Receipt receipt = broker.publish(Events.EXCHANGE, Events.FINISHED + news.program(), news.event());
            if (receipt == Receipt.BROKER_AWAY) {
                // The next ones would fare no better.
                return;
            }
            // Also if the program has no queue: whoever wants to know asks again.
            letters.reported(news);
        }
    }
}
