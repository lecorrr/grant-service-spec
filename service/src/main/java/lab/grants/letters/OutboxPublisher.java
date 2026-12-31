package lab.grants.letters;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import lab.grants.cases.Letter;
import lab.grants.cases.Letters;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Hands the letters over to the broker, one after the other, and notes each one that the broker has on its disk. If the
 * service dies before the note, the letter goes a second time, and the letters service knows its number.
 */
@Component
class OutboxPublisher {
    private static final Logger LOG = LoggerFactory.getLogger(OutboxPublisher.class);
    private static final int BATCH = 100;
    private static final int RECEIPT_SECONDS = 5;

    private final Letters letters;
    private final RabbitTemplate broker;
    private boolean brokerIsAway;

    OutboxPublisher(Letters letters, RabbitTemplate broker) {
        this.letters = letters;
        this.broker = broker;
    }

    @Scheduled(fixedDelayString = "${grants.letters.poll}")
    void handOver() throws InterruptedException {
        try {
            for (Letter letter : letters.toHandOver(BATCH)) {
                publish(letter);
                letters.handedOver(letter.id());
                if (brokerIsAway) {
                    LOG.info("The broker takes letters again");
                    brokerIsAway = false;
                }
            }
        } catch (AmqpException e) {
            // Said once, and not every second until it is back.
            if (!brokerIsAway) {
                LOG.warn(
                        "Letters wait for the broker: {}",
                        NestedExceptionUtils.getMostSpecificCause(e).toString());
                brokerIsAway = true;
            }
        }
    }

    private void publish(Letter letter) throws InterruptedException {
        CorrelationData receipt = new CorrelationData(letter.id().toString());
        broker.send(Events.EXCHANGE, Events.REQUESTED, message(letter), receipt);
        try {
            CorrelationData.Confirm confirm = receipt.getFuture().get(RECEIPT_SECONDS, TimeUnit.SECONDS);
            if (!confirm.ack()) {
                throw new AmqpException("not taken: " + confirm.reason());
            }
        } catch (ExecutionException | TimeoutException e) {
            throw new AmqpException("no receipt", e);
        }
        if (receipt.getReturned() != null) {
            throw new AmqpException("no queue for " + Events.REQUESTED);
        }
    }

    private Message message(Letter letter) {
        byte[] event = Events.JSON.writeValueAsBytes(new Events.LetterRequested(
                letter.id(), letter.requestedAt(), letter.to(), letter.subject(), letter.text()));
        return MessageBuilder.withBody(event)
                .setContentType(MessageProperties.CONTENT_TYPE_JSON)
                .setType("LetterRequested")
                // The letters service answers to this name, and the broker makes sure that it is ours.
                .setUserId(broker.getConnectionFactory().getUsername())
                .setDeliveryMode(MessageDeliveryMode.PERSISTENT)
                .build();
    }
}
