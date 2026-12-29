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

    static NextStep of(Application application) {
        LocalDate decideBy = application.decideBy();
        return switch (application.status()) {
            case REGISTERED ->
                new NextStep(Actor.REGISTRY, "Чекаємо на відповідь ЄДР. Від вас нічого не потрібно.", decideBy);
            case IN_REVIEW -> new NextStep(Actor.AGENCY, "Заяву розглядає спеціаліст.", decideBy);
            case SUSPENDED -> new NextStep(Actor.APPLICANT, "Виправте недоліки й надішліть заяву ще раз.", null);
            case HEARING -> new NextStep(Actor.APPLICANT, "Поясніть, чому не згодні з підставою відмови.", null);
            case AWAITING_DECISION -> new NextStep(Actor.AGENCY, "Рішення затверджує керівник відділу.", decideBy);
            case APPROVED -> new NextStep(Actor.NOBODY, "Справу завершено.", null);
            case REFUSED, CLOSED -> new NextStep(Actor.NOBODY, "Справу завершено. Ви можете подати нову заяву.", null);
        };
    }
}
