package lab.letters;

import lab.broker.EventReader;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;

/** The broker forgets a request when this has returned, and by then it is in the database. */
@Component
class RequestListener {
    private final LetterStore letters;

    RequestListener(LetterStore letters) {
        this.letters = letters;
    }

    @RabbitListener(queues = Events.REQUESTED_QUEUE)
    void requested(Message message) {
        Events.LetterRequested request = EventReader.read(message, Events.LetterRequested.class);
        String program = message.getMessageProperties().getReceivedUserId();
        if (program == null) {
            throw new AmqpRejectAndDontRequeueException("Not signed: " + request.letterId());
        }
        try {
            letters.receive(program, request);
        } catch (DataIntegrityViolationException e) {
            throw new AmqpRejectAndDontRequeueException("Not as the contract says: " + request.letterId() + ", "
                    + NestedExceptionUtils.getMostSpecificCause(e).getMessage());
        }
    }
}
