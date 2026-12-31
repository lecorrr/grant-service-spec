package lab.broker;

import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

public final class EventReader {
    /** Not the mapper of an API: a field that somebody adds to an event later is no mistake. */
    static final JsonMapper JSON = JsonMapper.builder().build();

    private EventReader() {}

    /**
     * Reads the event that has the name of its class as its type.
     *
     * @throws AmqpRejectAndDontRequeueException if it is another one or nonsense. It will never make sense, so the broker
     *     puts it aside instead of bringing it again.
     */
    public static <T> T read(Message message, Class<T> type) {
        if (!type.getSimpleName().equals(message.getMessageProperties().getType())) {
            throw new AmqpRejectAndDontRequeueException("Not a " + type.getSimpleName());
        }
        try {
            return JSON.readValue(message.getBody(), type);
        } catch (JacksonException e) {
            // Its message quotes the event, and this one goes into the log.
            throw new AmqpRejectAndDontRequeueException("A " + type.getSimpleName() + " that is not in the contract");
        }
    }
}
