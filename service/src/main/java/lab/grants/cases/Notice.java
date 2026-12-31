package lab.grants.cases;

import java.time.LocalDate;
import org.jspecify.annotations.Nullable;

/** What to tell an applicant, in the application itself and by a letter, and the last day to act if they have to. */
record Notice(String subject, String text, @Nullable LocalDate actBy) {}
