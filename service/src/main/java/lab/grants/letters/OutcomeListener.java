package lab.grants.letters;

import lab.broker.EventReader;
import lab.grants.cases.Letter;
import lab.grants.cases.Letters;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;

/** Notes how a letter ended. News that will never make sense goes to the queue letters.dead. */
@Component
class OutcomeListener {
    private final Letters letters;

    OutcomeListener(Letters letters) {
        this.letters = letters;
    }

    @RabbitListener(queues = Events.FINISHED_QUEUE)
    void finished(Message message) {
        Events.LetterFinished news = EventReader.read(message, Events.LetterFinished.class);
        try {
            if (!letters.finish(news.letterId(), new Letter.End(news.finishedAt(), news.outcome(), news.reason()))) {
                throw new AmqpRejectAndDontRequeueException("There is no letter " + news.letterId());
            }
        } catch (DataIntegrityViolationException e) {
            throw new AmqpRejectAndDontRequeueException("Not as the contract says: " + news.letterId(), e);
        }
    }
}
