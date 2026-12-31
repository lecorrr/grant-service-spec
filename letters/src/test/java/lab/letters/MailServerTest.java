package lab.letters;

import static lab.letters.SmtpServer.CONNECTION;
import static lab.letters.SmtpServer.END;
import static lab.letters.SmtpServer.HANG_UP;
import static lab.letters.SmtpServer.SILENCE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.params.provider.Arguments.arguments;

import jakarta.mail.Session;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.KeyStore;
import java.time.Instant;
import java.time.InstantSource;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.ssl.SslAutoConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.mail.autoconfigure.MailSenderAutoConfiguration;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.util.StringUtils;

/** What becomes of a letter at each step of the conversation, with the settings of application.yaml. */
class MailServerTest {
    private static final Instant NOW = Instant.parse("2026-12-28T09:30:00Z");
    private static final UUID ID = UUID.fromString("019b7436-4b5c-7d3e-8f10-2a3b4c5d6e7f");
    private static final String TEXT = "Заяву ДЗ-2026-000017 зареєстровано.\n.Крапка на початку рядка\n\n* Кінець";

    private final SmtpServer server = new SmtpServer();

    @AfterEach
    void close() {
        server.close();
    }

    @Test
    @DisplayName("AC-18.1 AC-18.4 A letter is plain text and nothing else, with the subject as it was given")
    void letterIsPlainText() throws Exception {
        assertThat(send(letterTo("osbb.sokil@example.com"))).isEqualTo(new Answer.Accepted());

        SmtpServer.Mail mail = server.mails().getFirst();
        assertThat(mail.from()).startsWith("MAIL FROM:<no-reply@agency.example>");
        assertThat(mail.to()).startsWith("RCPT TO:<osbb.sokil@example.com>");
        MimeMessage message = new MimeMessage(
                Session.getInstance(new Properties()),
                new ByteArrayInputStream(mail.content().getBytes(StandardCharsets.US_ASCII)));
        assertThat(message.getFrom())
                .containsExactly(new InternetAddress("no-reply@agency.example", "Агенція", "UTF-8"));
        assertThat(message.getFrom()[0]).hasToString("=?UTF-8?B?0JDQs9C10L3RhtGW0Y8=?= <no-reply@agency.example>");
        assertThat(message.getAllRecipients()).containsExactly(new InternetAddress("osbb.sokil@example.com"));
        assertThat(message.getSubject()).isEqualTo("Заява ДЗ-2026-000017: зареєстровано");
        assertThat(message.getContentType()).isEqualTo("text/plain; charset=UTF-8");
        assertThat(message.getContent()).isEqualTo(TEXT.replace("\n", "\r\n"));
        assertThat(message.getSentDate()).isEqualTo(NOW);
        assertThat(message.getMessageID()).isEqualTo("<" + ID + "@agency.example>");
        assertThat(message.getHeader("Auto-Submitted")).containsExactly("auto-generated");
    }

    static Stream<Arguments> answers() {
        return Stream.of(
                // The server knows nothing of the letter yet.
                arguments(CONNECTION, "554 5.3.2 No service", new Answer.Away("response: 554 5.3.2 No service")),
                arguments(CONNECTION, HANG_UP, new Answer.Away("response: connection closed")),
                arguments(CONNECTION, SILENCE, new Answer.Away("no answer: SocketTimeoutException, Read timed out")),
                arguments("MAIL", "550 5.7.1 Sender rejected", new Answer.Away("550 5.7.1 Sender rejected")),
                arguments("MAIL", "452 4.3.1 Disk full", new Answer.Away("452 4.3.1 Disk full")),
                // Now it does.
                arguments("RCPT", "550 5.1.1 No such user", new Answer.Refused("550 5.1.1 No such user")),
                arguments("RCPT", "450 4.2.0 Greylisted", new Answer.Later("450 4.2.0 Greylisted")),
                arguments("RCPT", "421 4.7.0 Too many", new Answer.Away("421 4.7.0 Too many")),
                arguments("DATA", "554 5.5.1 No recipients", new Answer.Refused("554 5.5.1 No recipients")),
                arguments(
                        END,
                        "552-5.3.4 It is\r\n552 5.3.4 too big",
                        new Answer.Refused("552-5.3.4 It is 552 5.3.4 too big")),
                arguments(END, "451 4.3.0 Try later", new Answer.Later("451 4.3.0 Try later")),
                arguments(END, HANG_UP, new Answer.Later("connection closed")),
                arguments(END, SILENCE, new Answer.Later("no answer: SocketTimeoutException, Read timed out")));
    }

    @ParameterizedTest(name = "{0}: {1}")
    @MethodSource("answers")
    void answerDependsOnTheStep(String command, String reply, Answer expected) {
        server.answer(command, reply);

        Answer answer = send(letterTo("osbb.sokil@example.com"));

        assertThat(answer).hasSameClassAs(expected);
        assertThat(reason(answer)).endsWith(reason(expected));
    }

    /** The region changes its server and forgets us. No letter may be lost by that. */
    @ParameterizedTest
    @ValueSource(strings = {"554 5.7.1 Relay access denied", "550-5.7.54 Unable to relay\r\n550 5.7.54 for you"})
    void refusalOfUsIsNotForGood(String reply) {
        server.answer("RCPT", reply);

        assertThat(send(letterTo("osbb.sokil@example.com"))).isEqualTo(new Answer.Later(reply.replace("\r\n", " ")));
    }

    @Test
    void nobodyListens() {
        server.close();

        Answer answer = send(letterTo("osbb.sokil@example.com"));

        assertThat(answer).isInstanceOf(Answer.Away.class);
        assertThat(reason(answer)).startsWith("no answer: ConnectException, Connection refused");
    }

    @Test
    void longAnswerIsCutToWhatTheContractAllows() {
        server.answer("RCPT", "550 5.1.1 " + "x".repeat(600));

        assertThat(send(letterTo("osbb.sokil@example.com")))
                .isEqualTo(new Answer.Refused("550 5.1.1 " + "x".repeat(490)));
    }

    @ParameterizedTest
    @CsvSource({
        "голова@example.com",
        "a>b@example.com",
        ".dot@example.com",
        "'a@example.com,b'",
        "head@example..com",
        "head@[127.0.0.1"
    })
    void notAMailAddress(String address) {
        assertThat(send(letterTo(address))).isEqualTo(new Answer.Refused("not a mail address"));
        assertThat(server.commands()).isEmpty();
    }

    @Test
    void domainInUkrainianHasAnAsciiName() {
        send(letterTo("osbb@сокіл.укр"));

        assertThat(server.mails().getFirst().to()).startsWith("RCPT TO:<osbb@xn--j1achl1i.xn--j1amh>");
    }

    /** The server on the stand has no encryption, so what the real one gets is only seen here. */
    @Nested
    class Encrypted {
        @TempDir
        Path files;

        @Test
        void withoutEncryptionNothingIsSaid() {
            assertThat(send(letterTo("osbb.sokil@example.com"), "MAIL_TLS=true"))
                    .isEqualTo(new Answer.Away("STARTTLS is required but host does not support STARTTLS"));
            assertThat(server.commands()).allMatch(command -> command.startsWith("EHLO"));
        }

        @Test
        void passwordIsOnlyForTheServerThatWeTrust() throws Exception {
            try (SmtpServer encrypted = new SmtpServer(certificate())) {
                String[] login = {
                    "MAIL_TLS=true", "MAIL_PORT=" + encrypted.port(), "MAIL_USER=agency", "MAIL_PASSWORD=secret"
                };
                String[] trust = {
                    "spring.ssl.bundle.pem.region.truststore.certificate=file:" + files.resolve("mail.pem"),
                    "spring.mail.ssl.bundle=region",
                    "spring.mail.ssl.enabled=false"
                };

                Answer stranger = send(letterTo("osbb.sokil@example.com"), login);
                assertThat(reason(stranger)).startsWith("no answer: SunCertPathBuilderException");
                assertThat(encrypted.commands()).noneMatch(command -> command.startsWith("AUTH"));

                Answer known =
                        send(letterTo("osbb.sokil@example.com"), StringUtils.concatenateStringArrays(login, trust));
                assertThat(known).isEqualTo(new Answer.Accepted());
                assertThat(encrypted.commands()).anyMatch(command -> command.startsWith("AUTH PLAIN "));

                encrypted.answer("AUTH", "535 5.7.8 Bad password");
                assertThat(send(letterTo("osbb.sokil@example.com"), StringUtils.concatenateStringArrays(login, trust)))
                        .isEqualTo(new Answer.Away("535 5.7.8 Bad password"));
            }
        }

        /** Of a server called localhost that has signed itself, and its certificate in mail.pem. */
        private SSLContext certificate() throws Exception {
            Path keys = files.resolve("mail.p12");
            keytool(
                    keys,
                    "-genkeypair",
                    "-alias",
                    "mail",
                    "-keyalg",
                    "EC",
                    "-dname",
                    "CN=localhost",
                    "-ext",
                    "san=dns:localhost");
            keytool(
                    keys,
                    "-exportcert",
                    "-alias",
                    "mail",
                    "-rfc",
                    "-file",
                    files.resolve("mail.pem").toString());
            KeyManagerFactory factory = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
            factory.init(KeyStore.getInstance(keys.toFile(), "password".toCharArray()), "password".toCharArray());
            SSLContext context = SSLContext.getInstance("TLS");
            context.init(factory.getKeyManagers(), null, null);
            return context;
        }

        private static void keytool(Path keys, String... arguments) throws Exception {
            List<String> command = new ArrayList<>(List.of(
                    Path.of(System.getProperty("java.home"), "bin", "keytool").toString(),
                    "-keystore",
                    keys.toString(),
                    "-storepass",
                    "password"));
            command.addAll(List.of(arguments));
            assertThat(new ProcessBuilder(command).inheritIO().start().waitFor())
                    .isZero();
        }
    }

    private static String reason(Answer answer) {
        return switch (answer) {
            case Answer.Accepted() -> "";
            case Answer.Refused(String reason) -> reason;
            case Answer.Later(String reason) -> reason;
            case Answer.Away(String reason) -> reason;
        };
    }

    private Answer send(Letter letter, String... settings) {
        AtomicReference<Answer> answer = new AtomicReference<>();
        new ApplicationContextRunner()
                .withInitializer(new ConfigDataApplicationContextInitializer())
                .withConfiguration(AutoConfigurations.of(MailSenderAutoConfiguration.class, SslAutoConfiguration.class))
                .withUserConfiguration(OnlyMail.class)
                .withPropertyValues(
                        "MAIL_HOST=localhost",
                        "MAIL_PORT=" + server.port(),
                        "MAIL_TLS=false",
                        "MAIL_SENDER=no-reply@agency.example",
                        "MAIL_SENDER_NAME=Агенція",
                        "spring.mail.properties.mail.smtp.timeout=300")
                .withPropertyValues(settings)
                .run(context -> answer.set(context.getBean(MailServer.class).send(letter)));
        return answer.get();
    }

    private static Letter letterTo(String address) {
        return new Letter("grants", ID, NOW, address, "Заява ДЗ-2026-000017: зареєстровано", TEXT, 0);
    }

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(Sender.class)
    @Import(MailServer.class)
    static class OnlyMail {
        @Bean
        InstantSource clock() {
            return InstantSource.fixed(NOW);
        }
    }
}
