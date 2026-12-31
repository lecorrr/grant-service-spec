package lab.broker;

import java.time.Duration;
import java.util.concurrent.locks.LockSupport;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.listener.ConditionalRejectingErrorHandler;
import org.springframework.amqp.rabbit.config.ContainerCustomizer;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.rabbit.listener.SimpleMessageListenerContainer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.util.backoff.ExponentialBackOff;

/** A service imports it, and broker.yaml with it. */
@Configuration(proxyBeanMethods = false)
public class BrokerConfiguration {
    private static final Logger LOG = LoggerFactory.getLogger(BrokerConfiguration.class);

    @Bean
    EventPublisher eventPublisher(RabbitTemplate broker) {
        return new EventPublisher(broker);
    }

    /** Events without sense and a broker that is away may last for days. The log has to stay readable. */
    @Bean
    ContainerCustomizer<SimpleMessageListenerContainer> quietListener() {
        return listener -> {
            listener.setErrorHandler(new OneLine());
            ExponentialBackOff pauses = new ExponentialBackOff(1_000, 2);
            pauses.setMaxInterval(60_000);
            listener.setRecoveryBackOff(pauses);
        };
    }

    private static final class OneLine extends ConditionalRejectingErrorHandler {
        private static final Duration PAUSE = Duration.ofSeconds(1);

        @Override
        public void handleError(Throwable failure) {
            super.handleError(failure);
            if (!(failure.getCause() instanceof AmqpRejectAndDontRequeueException)) {
                // It makes sense, but not now, and the broker is about to bring it again.
                LockSupport.parkNanos(PAUSE.toNanos());
            }
        }

        @Override
        protected void log(Throwable failure) {
            // What we refuse ourselves says why. Everything else has its reason at the bottom.
            Throwable reason = failure.getCause() instanceof AmqpRejectAndDontRequeueException refusal
                    ? refusal
                    : NestedExceptionUtils.getMostSpecificCause(failure);
            LOG.warn("An event was not taken: {}", reason.toString());
        }
    }
}
