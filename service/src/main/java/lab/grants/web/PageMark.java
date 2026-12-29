package lab.grants.web;

import static java.nio.charset.StandardCharsets.US_ASCII;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.Base64;
import java.util.UUID;
import lab.grants.cases.WorkItem.Place;

/** The place in a queue as a word that the client gives back and does not read. */
final class PageMark {
    private static final int DATE_LENGTH = "2026-10-18".length();

    private PageMark() {}

    static String write(Place place) {
        return Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString((place.decideBy() + place.id().toString()).getBytes(US_ASCII));
    }

    static Place read(String mark) {
        try {
            String text = new String(Base64.getUrlDecoder().decode(mark), US_ASCII);
            return new Place(
                    LocalDate.parse(text.substring(0, DATE_LENGTH)), UUID.fromString(text.substring(DATE_LENGTH)));
        } catch (IllegalArgumentException | DateTimeException | StringIndexOutOfBoundsException e) {
            throw new MalformedRequest("after", e);
        }
    }

    /** A mark that this service did not write. */
    static final class MalformedRequest extends RuntimeException {
        private static final long serialVersionUID = 1;

        MalformedRequest(String parameter, Exception cause) {
            super(parameter, cause);
        }
    }
}
