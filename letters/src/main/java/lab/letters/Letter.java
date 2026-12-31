package lab.letters;

import java.time.Instant;
import java.util.UUID;

/**
 * A letter that is on its way out.
 *
 * @param delays how often the mail server has said "later"
 */
record Letter(String program, UUID id, Instant receivedAt, String to, String subject, String text, int delays) {}
