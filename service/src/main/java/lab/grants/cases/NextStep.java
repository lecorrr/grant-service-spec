package lab.grants.cases;

import java.time.LocalDate;
import org.jspecify.annotations.Nullable;

/** Who has to act now, how, and until which day. */
public record NextStep(Actor actor, String text, @Nullable LocalDate by) {
    public enum Actor {
        APPLICANT,
        AGENCY,
        REGISTRY,
        NOBODY
    }

    /** The day is the last one for the applicant, where it is the applicant's turn. */
    static NextStep of(Application application, @Nullable LocalDate respondBy) {
        LocalDate decideBy = application.decideBy();
        return switch (application.status()) {
            case REGISTERED ->
                new NextStep(
                        Actor.REGISTRY,
                        "Чекаємо на відповідь державних реєстрів. Від вас нічого не потрібно.",
                        decideBy);
            case IN_REVIEW -> new NextStep(Actor.AGENCY, "Заяву розглядає спеціаліст.", decideBy);
            case SUSPENDED -> new NextStep(Actor.APPLICANT, "Виправте недоліки й надішліть заяву ще раз.", respondBy);
            case HEARING -> new NextStep(Actor.APPLICANT, "Поясніть, чому не згодні з підставою відмови.", respondBy);
            case AWAITING_DECISION -> new NextStep(Actor.AGENCY, "Рішення затверджує керівник відділу.", decideBy);
            case APPROVED -> new NextStep(Actor.NOBODY, "Справу завершено.", null);
            case REFUSED, CLOSED, WITHDRAWN ->
                new NextStep(Actor.NOBODY, "Справу завершено. Ви можете подати нову заяву.", null);
        };
    }
}
