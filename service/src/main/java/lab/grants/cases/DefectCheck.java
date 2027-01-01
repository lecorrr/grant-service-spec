package lab.grants.cases;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.SortedMap;
import java.util.TreeMap;
import lab.grants.cases.CaseException.UnfitDefects;
import lab.grants.cases.CaseException.UnfitDefects.Reason;
import lab.grants.cases.Review.Defect;
import lab.grants.cases.ReviewStore.Told;
import org.jspecify.annotations.Nullable;

/** Compares what a specialist wants corrected with the application as it is, and with what was told before. */
final class DefectCheck {
    private final List<Submission.Building> buildings;
    private final List<Told> told;

    DefectCheck(List<Submission.Building> buildings, List<Told> told) {
        this.buildings = buildings;
        this.told = told;
    }

    /**
     * Returns the same defects, each with its building: where there is only one, nobody has to name it.
     *
     * @throws UnfitDefects with every defect that cannot be told
     */
    Review.Suspend check(Review.Suspend suspend) {
        List<Defect> fit = new ArrayList<>();
        SortedMap<Integer, Reason> unfit = new TreeMap<>();
        for (int place = 0; place < suspend.defects().size(); place++) {
            Defect defect = withTheOnlyBuilding(suspend.defects().get(place));
            Reason reason = reasonAgainst(defect, fit);
            if (reason == null) {
                fit.add(defect);
            } else {
                unfit.put(place, reason);
            }
        }
        if (!unfit.isEmpty()) {
            throw new UnfitDefects(unfit);
        }
        return new Review.Suspend(fit);
    }

    private Defect withTheOnlyBuilding(Defect defect) {
        boolean clear = defect.code().isAboutABuilding() && defect.building() == null && buildings.size() == 1;
        return clear ? defect.of(buildings.getFirst()) : defect;
    }

    private @Nullable Reason reasonAgainst(Defect defect, List<Defect> others) {
        if (!defect.code().isAboutABuilding()) {
            if (defect.building() != null) {
                return Reason.NOT_ABOUT_A_BUILDING;
            }
        } else if (defect.building() == null && buildings.size() > 1) {
            return Reason.BUILDING_NOT_NAMED;
        } else if (defect.building() != null && find(defect.building()).isEmpty()) {
            return Reason.BUILDING_NOT_IN_THE_APPLICATION;
        }
        if (others.stream().anyMatch(defect::isAboutTheSameAs)) {
            return Reason.TWICE;
        }
        return told.stream().anyMatch(earlier -> isToldAgain(earlier, defect)) ? Reason.TOLD_BEFORE : null;
    }

    /**
     * Mostly it is the identifier itself that gets corrected. Then the building stands where the other one stood, and it
     * is the same. A defect from before there were several buildings names none, so it may have been about any.
     */
    private boolean isToldAgain(Told earlier, Defect defect) {
        if (earlier.code() != defect.code()) {
            return false;
        }
        if (earlier.building() == null || !defect.code().isAboutABuilding()) {
            return true;
        }
        if (find(earlier.building()).isPresent()) {
            return earlier.building().equals(defect.building());
        }
        Submission.Building now = defect.building() == null
                ? buildings.getFirst()
                : find(defect.building()).orElseThrow();
        return now.address().equals(earlier.address());
    }

    private Optional<Submission.Building> find(String identifier) {
        return buildings.stream()
                .filter(building -> identifier.equals(building.identifier()))
                .findAny();
    }
}
