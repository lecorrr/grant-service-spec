package lab.grants.letters;

import lab.grants.cases.Letter;
import lab.grants.cases.Letters;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;

/**
 * Notes how a letter ended. News that will never make sense goes to the queue letters.dead. Without the database the
 * broker gets its news back and brings it again: the wait for a connection is the pause between the two.
 */
@Component
class OutcomeListener {
    private final Letters letters;

    OutcomeListener(Letters letters) {
        this.letters = letters;
    }

    @RabbitListener(queues = Events.FINISHED_QUEUE)
    void finished(Message message) {
        Events.LetterFinished news = read(message);
        try {
            if (!letters.finish(news.letterId(), new Letter.End(news.finishedAt(), news.outcome(), news.reason()))) {
                throw new AmqpRejectAndDontRequeueException("There is no letter " + news.letterId());
            }
        } catch (DataIntegrityViolationException e) {
            throw new AmqpRejectAndDontRequeueException("Not as the contract says: " + news.letterId(), e);
        }
    }

    private static Events.LetterFinished read(Message message) {
        String type = message.getMessageProperties().getType();
        if (!"LetterFinished".equals(type)) {
            throw new AmqpRejectAndDontRequeueException("Of an unknown type");
        }
        try {
            return Events.JSON.readValue(message.getBody(), Events.LetterFinished.class);
        } catch (JacksonException e) {
            // Its message quotes the news.
            throw new AmqpRejectAndDontRequeueException("Not the JSON of the contract");
        }
    }
}
