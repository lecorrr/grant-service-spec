package lab.grants.web;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.IntStream;
import lab.grants.api.model.Defect;
import lab.grants.api.model.FieldError;
import lab.grants.api.model.ReviewOutcome;
import lab.grants.api.model.ReviewRequest;
import lab.grants.cases.Review;

/** The contract cannot say that one field depends on another, so this is checked here. */
final class ReviewRequests {
    private ReviewRequests() {}

    static Review read(ReviewRequest request) {
        List<FieldError> errors = errors(request);
        if (!errors.isEmpty()) {
            throw new InvalidRequest(errors);
        }
        return switch (request.getOutcome()) {
            case APPROVE -> new Review.Approve();
            case SUSPEND ->
                new Review.Suspend(
                        defects(request).stream().map(Contract::defect).toList());
            case REFUSE -> new Review.Refuse(Contract.ground(Objects.requireNonNull(request.getRefusalGround())));
        };
    }

    /** Names the places of the defects that the applicant was told about before. */
    static InvalidRequest repeated(ReviewRequest request, Set<Review.DefectCode> toldBefore) {
        List<Defect> defects = defects(request);
        return new InvalidRequest(IntStream.range(0, defects.size())
                .filter(i -> toldBefore.contains(Contract.defect(defects.get(i)).code()))
                .mapToObj(i -> FieldErrors.notAllowed(
                        codeOf(i), "Через цей недолік заяву вже залишали без руху, вдруге не можна"))
                .toList());
    }

    private static List<FieldError> errors(ReviewRequest request) {
        List<Defect> defects = defects(request);
        boolean suspends = request.getOutcome() == ReviewOutcome.SUSPEND;
        boolean refuses = request.getOutcome() == ReviewOutcome.REFUSE;
        List<FieldError> errors = new ArrayList<>();
        if (suspends && defects.isEmpty()) {
            errors.add(FieldErrors.required("defects"));
        }
        if (!suspends && !defects.isEmpty()) {
            errors.add(FieldErrors.notAllowed("defects", "Недоліки вказують, лише коли заяву залишають без руху"));
        }
        if (refuses && request.getRefusalGround() == null) {
            errors.add(FieldErrors.required("refusalGround"));
        }
        if (!refuses && request.getRefusalGround() != null) {
            errors.add(FieldErrors.notAllowed("refusalGround", "Підставу вказують, лише коли відмовляють"));
        }
        Set<Defect.CodeEnum> seen = EnumSet.noneOf(Defect.CodeEnum.class);
        for (int i = 0; i < defects.size(); i++) {
            if (!seen.add(defects.get(i).getCode())) {
                errors.add(FieldErrors.notAllowed(codeOf(i), "Цей недолік уже є у списку"));
            }
        }
        return errors;
    }

    private static List<Defect> defects(ReviewRequest request) {
        return Objects.requireNonNullElse(request.getDefects(), List.of());
    }

    private static String codeOf(int index) {
        return "defects[%d].code".formatted(index);
    }
}
