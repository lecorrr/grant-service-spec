package lab.grants.cases;

import java.time.LocalDate;

/** What the order of the programme says about an application before anybody has looked at it. */
public interface Programme {
    /**
     * How many buildings one application may have.
     *
     * @param registeredOn because every application keeps the edition of that day
     */
    int mostBuildings(LocalDate registeredOn);

    /** Whether an association that got its money may file another application, for other buildings. */
    boolean againAfterApproval(LocalDate registeredOn);
}
