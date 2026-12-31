package lab.testkit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.params.provider.Arguments.arguments;

import com.rabbitmq.client.AMQP.BasicProperties;
import com.rabbitmq.client.AuthenticationFailureException;
import com.rabbitmq.client.Channel;
import com.rabbitmq.client.Connection;
import com.rabbitmq.client.ConnectionFactory;
import com.rabbitmq.client.ShutdownSignalException;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/** Each program can do with the broker what letters.md says, and nothing else. */
class BrokerRightsIT {
    private static final Broker BROKER = new Broker();

    interface Action {
        void in(Channel channel) throws Exception;
    }

    @BeforeAll
    static void start() {
        BROKER.start();
    }

    static Stream<Arguments> allowed() {
        return Stream.of(
                arguments("grants", "ask for a letter", send("letters", "requested", "grants")),
                arguments("grants", "read its news", read("letters.finished.grants")),
                arguments("letters", "read the requests", read("letters.requested")),
                arguments("letters", "tell how a letter ended", send("letters", "finished.grants", "letters")));
    }

    @ParameterizedTest(name = "{0} can {1}")
    @MethodSource
    void allowed(String program, String what, Action action) throws Exception {
        try (Connection connection = signIn(program, Passwords.of(program));
                Channel channel = connection.createChannel()) {
            action.in(channel);
        }
    }

    static Stream<Arguments> forbidden() {
        return Stream.concat(
                Stream.of("grants", "letters")
                        .flatMap(program -> Stream.of(
                                arguments(program, "read what was put aside", read("letters.dead")),
                                arguments(program, "go round the exchange", send("", "letters.requested", program)),
                                arguments(program, "make a queue", (Action) Channel::queueDeclare),
                                arguments(program, "delete a queue", (Action)
                                        channel -> channel.queueDelete("letters.requested")),
                                arguments(program, "delete the exchange", (Action)
                                        channel -> channel.exchangeDelete("letters")))),
                Stream.of(
                        arguments("grants", "read the requests of others", read("letters.requested")),
                        // Whoever may read a queue may empty it, so this is only about the queue of the other.
                        arguments("grants", "empty the queue of requests", (Action)
                                channel -> channel.queuePurge("letters.requested")),
                        arguments("grants", "invent news", send("letters", "finished.grants", "grants")),
                        arguments("grants", "ask under another name", send("letters", "requested", "letters")),
                        arguments("letters", "read the news of a program", read("letters.finished.grants")),
                        arguments("letters", "ask for a letter", send("letters", "requested", "letters"))));
    }

    @ParameterizedTest(name = "{0} cannot {1}")
    @MethodSource
    void forbidden(String program, String what, Action action) throws Exception {
        try (Connection connection = signIn(program, Passwords.of(program))) {
            Channel channel = connection.createChannel();

            assertThatThrownBy(() -> action.in(channel))
                    .extracting(error -> error instanceof ShutdownSignalException ? error : error.getCause())
                    .asString()
                    .containsAnyOf("ACCESS_REFUSED", "user_id property set to 'letters' but authenticated user was");
        }
        assertThat(BROKER.rabbitmqctl("list_queues", "name")).contains("letters.requested", "letters.dead");
    }

    @Test
    void thereIsNoUserThatEverybodyKnows() {
        assertThatThrownBy(() -> signIn("guest", "guest")).isInstanceOf(AuthenticationFailureException.class);
        assertThat(BROKER.rabbitmqctl("list_users").lines().map(line -> line.split("\t", -1)[0]))
                .containsExactlyInAnyOrder("user", "grants", "letters");
    }

    private static Connection signIn(String name, String password) throws Exception {
        ConnectionFactory connections = new ConnectionFactory();
        connections.setHost(BROKER.getHost());
        connections.setPort(BROKER.getMappedPort(5672));
        connections.setUsername(name);
        connections.setPassword(password);
        return connections.newConnection();
    }

    private static Action read(String queue) {
        return channel -> channel.basicGet(queue, true);
    }

    private static Action send(String exchange, String routingKey, String signature) {
        return channel -> {
            channel.confirmSelect();
            channel.basicPublish(
                    exchange,
                    routingKey,
                    new BasicProperties.Builder().userId(signature).build(),
                    new byte[0]);
            channel.waitForConfirmsOrDie(5_000);
        };
    }
}
