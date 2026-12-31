package lab.letters;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Whose letters these are, as the person who gets them sees it. */
@ConfigurationProperties("letters.sender")
record Sender(String address, String name) {}
