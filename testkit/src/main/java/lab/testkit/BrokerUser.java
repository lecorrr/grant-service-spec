package lab.testkit;

import com.rabbitmq.client.AMQP.BasicProperties;
import com.rabbitmq.client.Channel;
import com.rabbitmq.client.ConnectionFactory;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeoutException;
import tools.jackson.databind.JsonNode;

/** The program at the other end of the broker. It keeps everything that its queue brings. */
public final class BrokerUser {
    public record Received(BasicProperties properties, JsonNode event) {}

    private final List<Received> received = new CopyOnWriteArrayList<>();
    private final Channel channel;
    private final String queue;

    public BrokerUser(Broker broker, String name, String password, String queue) {
        ConnectionFactory connections = new ConnectionFactory();
        connections.setHost(broker.getHost());
        connections.setPort(broker.getMappedPort(5672));
        connections.setUsername(name);
        connections.setPassword(password);
        connections.setNetworkRecoveryInterval(200);
        this.queue = queue;
        try {
            channel = connections.newConnection().createChannel();
        } catch (IOException | TimeoutException e) {
            throw new IllegalStateException(e);
        }
        listen();
    }

    /** Has to be said again after the queue was away. */
    public void listen() {
        try {
            channel.basicConsume(
                    queue,
                    true,
                    (tag, delivery) -> received.add(
                            new Received(delivery.getProperties(), LettersContract.JSON.readTree(delivery.getBody()))),
                    tag -> {});
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public List<Received> received() {
        return received;
    }

    public void send(String routingKey, BasicProperties properties, String event) {
        try {
            channel.basicPublish("letters", routingKey, properties, event.getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
