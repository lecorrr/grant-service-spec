package lab.grants.cases;

import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * What is known about one building of an application, apart from what the applicant says.
 *
 * @param sameBuilding the numbers of the other applications for it that got the money or still may
 */
public record BuildingReport(
        @Nullable BuildingAnswer answer,
        List<String> sameBuilding,
        List<BuildingFinding> findings,
        @Nullable Calculation calculation) {}
