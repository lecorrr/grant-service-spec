package lab.grants.letters;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.listener.ConditionalRejectingErrorHandler;
import org.springframework.amqp.rabbit.config.ContainerCustomizer;
import org.springframework.amqp.rabbit.listener.SimpleMessageListenerContainer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.backoff.ExponentialBackOff;

/** News without sense and a broker that is away may last for days. The log has to stay readable. */
@Configuration
class ListenerSettings {
    private static final Logger LOG = LoggerFactory.getLogger(ListenerSettings.class);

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
        @Override
        protected void log(Throwable failure) {
            LOG.warn("News of a letter was not taken: {}", String.valueOf(failure.getCause()));
        }
    }
}
