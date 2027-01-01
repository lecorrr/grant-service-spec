package lab.grants.rules;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Monday to Friday are working days. An exception is the other way round: a day off in the middle of the week, or a
 * Saturday to work on. Public holidays are not in here: while martial law lasts, people work on them, and nobody knows
 * the day when that ends.
 */
public record WorkingCalendar(Set<LocalDate> exceptions) {
    private static final Set<DayOfWeek> WEEKEND = Set.of(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY);

    public boolean isWorking(LocalDate day) {
        return WEEKEND.contains(day.getDayOfWeek()) == exceptions.contains(day);
    }

    /** This day, or the first working one after it. */
    LocalDate notBefore(LocalDate day) {
        return workingDays(day, 1).findFirst().orElseThrow();
    }

    /** The day after is the first one that counts. */
    LocalDate after(LocalDate day, int workingDays) {
        return workingDays(day.plusDays(1), 1)
                .skip(workingDays - 1L)
                .findFirst()
                .orElseThrow();
    }

    LocalDate before(LocalDate day, int workingDays) {
        return workingDays(day.minusDays(1), -1)
                .skip(workingDays - 1L)
                .findFirst()
                .orElseThrow();
    }

    private Stream<LocalDate> workingDays(LocalDate first, int step) {
        return Stream.iterate(first, day -> day.plusDays(step)).filter(this::isWorking);
    }
}
