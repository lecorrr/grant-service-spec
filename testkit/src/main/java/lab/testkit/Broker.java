package lab.testkit;

import java.util.Map;
import java.util.stream.Stream;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.MountableFile;

/** RabbitMQ with the queues, the users and the rights of the stand. */
public final class Broker extends GenericContainer<Broker> {
    public Broker() {
        super(System.getProperty("rabbitmq.image"));
        withEnv(Map.of(
                "GRANTS_BROKER_PASSWORD", Passwords.of("grants"),
                "LETTERS_BROKER_PASSWORD", Passwords.of("letters")));
        withCopyFileToContainer(MountableFile.forHostPath("../deploy/broker"), "/deploy/broker");
        withCreateContainerCmdModifier(
                container -> container.withUser("rabbitmq").withEntrypoint("sh", "/deploy/broker/start.sh"));
        withExposedPorts(5672);
        waitingFor(Wait.forLogMessage(".*Server startup complete.*", 1));
    }

    public String address() {
        return getHost() + ":" + getMappedPort(5672);
    }

    public int messagesIn(String queue) {
        return rabbitmqctl("list_queues", "name", "messages")
                .lines()
                .map(line -> line.split("\\s+", -1))
                .filter(line -> line[0].equals(queue))
                .mapToInt(line -> Integer.parseInt(line[1]))
                .findFirst()
                .orElseThrow();
    }

    /** What the person on duty would type. */
    public String rabbitmqctl(String... command) {
        return Commands.run(
                this,
                Stream.concat(Stream.of("rabbitmqctl", "--quiet"), Stream.of(command))
                        .toArray(String[]::new));
    }
}
