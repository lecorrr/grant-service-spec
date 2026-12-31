package lab.broker;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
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

/** Hands an event over and waits until the broker has it on its disk. That the broker is away is one of the answers. */
public final class EventPublisher {
    public enum Receipt {
        ON_DISK,
        NO_QUEUE,
        BROKER_AWAY
    }

    private static final Logger LOG = LoggerFactory.getLogger(EventPublisher.class);
    private static final int RECEIPT_SECONDS = 5;

    private final RabbitTemplate broker;
    /** The routing keys whose trouble is in the log already. */
    private final Set<String> blocked = ConcurrentHashMap.newKeySet();

    EventPublisher(RabbitTemplate broker) {
        this.broker = broker;
    }

    /** The type of the event is the name of its class. */
    public Receipt publish(String exchange, String routingKey, Object event) throws InterruptedException {
        CorrelationData receipt = new CorrelationData();
        try {
            broker.send(exchange, routingKey, message(event), receipt);
            CorrelationData.Confirm confirm = receipt.getFuture().get(RECEIPT_SECONDS, TimeUnit.SECONDS);
            if (!confirm.ack()) {
                return failed(Receipt.BROKER_AWAY, routingKey, "refused, " + confirm.reason());
            }
        } catch (AmqpException | ExecutionException | TimeoutException e) {
            return failed(
                    Receipt.BROKER_AWAY,
                    routingKey,
                    NestedExceptionUtils.getMostSpecificCause(e).toString());
        }
        if (receipt.getReturned() != null) {
            return failed(Receipt.NO_QUEUE, routingKey, "there is no queue for it");
        }
        if (blocked.remove(routingKey)) {
            LOG.info("The broker takes \"{}\" again", routingKey);
        }
        return Receipt.ON_DISK;
    }

    private Receipt failed(Receipt receipt, String routingKey, String why) {
        if (blocked.add(routingKey)) {
            LOG.warn("The broker does not take \"{}\": {}", routingKey, why);
        }
        return receipt;
    }

    private Message message(Object event) {
        return MessageBuilder.withBody(EventReader.JSON.writeValueAsBytes(event))
                .setContentType(MessageProperties.CONTENT_TYPE_JSON)
                .setType(event.getClass().getSimpleName())
                // The signature. The broker refuses the name of somebody else.
                .setUserId(broker.getConnectionFactory().getUsername())
                .setDeliveryMode(MessageDeliveryMode.PERSISTENT)
                .build();
    }
}
