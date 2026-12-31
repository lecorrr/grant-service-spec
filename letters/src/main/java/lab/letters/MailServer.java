package lab.letters;

import jakarta.mail.Address;
import jakarta.mail.Message.RecipientType;
import jakarta.mail.MessagingException;
import jakarta.mail.Transport;
import jakarta.mail.internet.AddressException;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import java.io.IOException;
import java.net.IDN;
import java.nio.charset.StandardCharsets;
import java.time.InstantSource;
import java.util.Date;
import java.util.regex.Pattern;
import org.eclipse.angus.mail.smtp.SMTPAddressFailedException;
import org.eclipse.angus.mail.smtp.SMTPSendFailedException;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * One SMTP conversation for each letter. JavaMailSender only lends its settings: it does not say at which step the server
 * refused, and it takes a connection that breaks at the goodbye for a letter that was not sent.
 */
@Component
class MailServer {
    private static final int LONGEST_REASON = 500;
    private static final int GOES_AWAY = 421;
    /** We may not send here, or not this. Set right at the server, the same letter goes through. */
    private static final Pattern POLICY = Pattern.compile("^5\\d\\d[ -]5\\.7\\.");

    private final JavaMailSenderImpl settings;
    private final InternetAddress sender;
    private final InstantSource clock;

    MailServer(JavaMailSenderImpl settings, Sender sender, InstantSource clock) throws IOException, AddressException {
        this.settings = settings;
        this.sender = new InternetAddress(sender.address(), sender.name(), StandardCharsets.UTF_8.name());
        this.sender.validate();
        this.clock = clock;
    }

    Answer send(Letter letter) {
        InternetAddress recipient;
        try {
            recipient = recipient(letter.to());
        } catch (AddressException | IllegalArgumentException e) {
            return new Answer.Refused("not a mail address");
        }
        Transport transport;
        try {
            transport = connect();
        } catch (MessagingException e) {
            return new Answer.Away(noAnswer(e));
        }
        try {
            transport.sendMessage(message(letter, recipient), new Address[] {recipient});
            return new Answer.Accepted();
        } catch (MessagingException e) {
            return answer(e);
        } finally {
            closeQuietly(transport);
        }
    }

    private MimeMessage message(Letter letter, InternetAddress recipient) throws MessagingException {
        MimeMessage message = new MimeMessage(settings.getSession());
        message.setFrom(sender);
        message.setRecipient(RecipientType.TO, recipient);
        message.setSubject(letter.subject(), StandardCharsets.UTF_8.name());
        message.setText(letter.text().replaceAll("\\R", "\r\n"), StandardCharsets.UTF_8.name());
        message.setSentDate(Date.from(clock.instant()));
        message.setHeader("Auto-Submitted", "auto-generated");
        message.saveChanges();
        // Now, because saveChanges makes up a new one. By this one two copies are known to be the same letter.
        message.setHeader("Message-ID", "<" + letter.id() + "@" + domain(sender.getAddress()) + ">");
        return message;
    }

    /** Mail servers know a domain in Ukrainian by its ASCII name. For the part before the @ there is no such name. */
    private static InternetAddress recipient(String address) throws AddressException {
        String mailbox = address.substring(0, address.lastIndexOf('@'));
        if (!StandardCharsets.US_ASCII.newEncoder().canEncode(mailbox)) {
            throw new AddressException("Not ASCII before the @");
        }
        return new InternetAddress(mailbox + "@" + IDN.toASCII(domain(address)), true);
    }

    private static String domain(String address) {
        return address.substring(address.lastIndexOf('@') + 1);
    }

    private Transport connect() throws MessagingException {
        Transport transport = settings.getSession().getTransport("smtp");
        transport.connect(
                settings.getHost(),
                settings.getPort(),
                StringUtils.hasText(settings.getUsername()) ? settings.getUsername() : null,
                settings.getPassword());
        return transport;
    }

    private static Answer answer(MessagingException failure) {
        for (Exception next = failure; next instanceof MessagingException e; next = e.getNextException()) {
            if (e instanceof SMTPSendFailedException refused) {
                // Until the server hears an address it knows nothing of the letter, so what it refuses then is us.
                return refused.getCommand().startsWith("MAIL")
                        ? new Answer.Away(words(refused))
                        : answer(refused.getReturnCode(), words(refused));
            }
            if (e instanceof SMTPAddressFailedException refused) {
                return answer(refused.getReturnCode(), words(refused));
            }
        }
        // Silent, or gone in the middle of a line. After the last line it may even have the letter.
        return new Answer.Later(noAnswer(failure));
    }

    private static Answer answer(int code, String words) {
        if (code == GOES_AWAY) {
            return new Answer.Away(words);
        }
        boolean forGood = code >= 500 && !POLICY.matcher(words).find();
        return forGood ? new Answer.Refused(words) : new Answer.Later(words);
    }

    private static String noAnswer(MessagingException failure) {
        Throwable cause = NestedExceptionUtils.getMostSpecificCause(failure);
        return cause instanceof MessagingException
                ? words(cause)
                : "no answer: " + cause.getClass().getSimpleName() + ", " + words(cause);
    }

    /** In one line, and not longer than the contract allows. */
    private static String words(Throwable failure) {
        String line = String.valueOf(failure.getMessage())
                .replace("[EOF]", "connection closed")
                .replaceAll("[\\s\\p{Cntrl}]+", " ")
                .strip();
        return line.substring(0, Math.min(line.length(), LONGEST_REASON));
    }

    private static void closeQuietly(Transport transport) {
        try {
            transport.close();
        } catch (MessagingException e) {
            // The answer about the letter is known by now.
        }
    }
}
