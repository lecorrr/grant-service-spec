package lab.grants.rules;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

/** The programme counts days, and a day begins at midnight in Kyiv. */
public final class Kyiv {
    public static final ZoneId ZONE = ZoneId.of("Europe/Kyiv");

    private Kyiv() {}

    public static LocalDate dayOf(Instant moment) {
        return LocalDate.ofInstant(moment, ZONE);
    }

    public static Instant startOf(LocalDate day) {
        return day.atStartOfDay(ZONE).toInstant();
    }

    /** A term that ends on this day is over at the midnight that follows. */
    public static Instant endOf(LocalDate day) {
        return startOf(day.plusDays(1));
    }
}
