package lab.grants.web;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import lab.grants.access.Caller;
import lab.grants.access.Role;
import lab.grants.api.model.FieldError;
import lab.grants.cases.AgencyDesk;
import lab.grants.cases.CaseException.UnfitDefects;
import lab.grants.cases.Review;
import lab.grants.cases.Review.Defect;
import lab.grants.cases.Review.Ground;
import lab.grants.cases.WorkItem;
import lab.grants.rules.ApplicationStatus;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/** What the agency's people ask for. The contract cannot say that one field depends on another: this is checked here. */
@Component
class AgencyRequests {
    /** A review whose parts may not fit together. */
    record Draft(
            Review.Outcome outcome,
            List<Defect> defects,
            @Nullable Ground ground,
            @Nullable String comment) {}

    private final AgencyDesk desk;
    private final Caller caller;

    AgencyRequests(AgencyDesk desk, Caller caller) {
        this.desk = desk;
        this.caller = caller;
    }

    AgencyDesk.Queue queue(@Nullable String after, int limit) {
        Set<ApplicationStatus> statuses = EnumSet.noneOf(ApplicationStatus.class);
        if (caller.is(Role.SPECIALIST)) {
            statuses.add(ApplicationStatus.IN_REVIEW);
        }
        if (caller.is(Role.HEAD)) {
            statuses.add(ApplicationStatus.AWAITING_DECISION);
        }
        return desk.queue(statuses, after == null ? WorkItem.Place.START : PageMark.read(after), limit);
    }

    void review(UUID applicationId, Draft draft) {
        List<FieldError> errors = errors(draft);
        if (!errors.isEmpty()) {
            throw new InvalidRequest(errors);
        }
        Review review = switch (draft.outcome()) {
            case APPROVE -> new Review.Approve();
            case SUSPEND -> new Review.Suspend(draft.defects());
            case REFUSE -> new Review.Refuse(Objects.requireNonNull(draft.ground()));
        };
        try {
            desk.review(caller.staff(), applicationId, review, draft.comment());
        } catch (UnfitDefects e) {
            throw new InvalidRequest(e.reasons().entrySet().stream()
                    .map(unfit -> unfit(unfit.getKey(), unfit.getValue()))
                    .toList());
        }
    }

    void confirm(UUID applicationId, @Nullable String comment) {
        if (comment != null) {
            throw new InvalidRequest(
                    List.of(FieldErrors.notAllowed("comment", "Зауваження потрібне лише тоді, коли заяву повертають")));
        }
        desk.confirm(caller.staff(), applicationId);
    }

    void returnForReview(UUID applicationId, @Nullable String comment) {
        if (comment == null) {
            throw new InvalidRequest(List.of(FieldErrors.required("comment")));
        }
        desk.returnForReview(caller.staff(), applicationId, comment);
    }

    private static FieldError unfit(int place, UnfitDefects.Reason reason) {
        String building = "defects[%d].building".formatted(place);
        return switch (reason) {
            case NOT_ABOUT_A_BUILDING ->
                FieldErrors.notAllowed(building, "Цей недолік стосується всієї заяви, а не будинку");
            case BUILDING_NOT_NAMED -> FieldErrors.required(building);
            case BUILDING_NOT_IN_THE_APPLICATION -> FieldErrors.notAllowed(building, "Такого будинку в заяві немає");
            case TWICE -> twice(place);
            case TOLD_BEFORE ->
                FieldErrors.notAllowed(codeOf(place), "Через цей недолік заяву вже залишали без руху, вдруге не можна");
        };
    }

    private static List<FieldError> errors(Draft draft) {
        boolean suspends = draft.outcome() == Review.Outcome.SUSPEND;
        boolean refuses = draft.outcome() == Review.Outcome.REFUSE;
        List<FieldError> errors = new ArrayList<>();
        if (suspends && draft.defects().isEmpty()) {
            errors.add(FieldErrors.required("defects"));
        }
        if (!suspends && !draft.defects().isEmpty()) {
            errors.add(FieldErrors.notAllowed("defects", "Недоліки вказують, лише коли заяву залишають без руху"));
        }
        if (refuses && draft.ground() == null) {
            errors.add(FieldErrors.required("refusalGround"));
        }
        if (!refuses && draft.ground() != null) {
            errors.add(FieldErrors.notAllowed("refusalGround", "Підставу вказують, лише коли відмовляють"));
        }
        for (int i = 0; i < draft.defects().size(); i++) {
            if (draft.defects().subList(0, i).stream().anyMatch(draft.defects().get(i)::isAboutTheSameAs)) {
                errors.add(twice(i));
            }
        }
        return errors;
    }

    private static FieldError twice(int place) {
        return FieldErrors.notAllowed(codeOf(place), "Цей недолік уже є у списку");
    }

    private static String codeOf(int index) {
        return "defects[%d].code".formatted(index);
    }
}
