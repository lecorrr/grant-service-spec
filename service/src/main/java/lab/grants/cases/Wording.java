package lab.grants.cases;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import lab.grants.cases.Review.Defect;
import lab.grants.rules.ApplicationStatus;

/** Every sentence the service writes to people, in one place. */
public final class Wording {
    static final String APPLICANT = "заявник";
    static final String SYSTEM = "система";

    private static final Locale UKRAINIAN = Locale.of("uk");
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMMM uuuu", UKRAINIAN);

    private Wording() {}

    /** The names of the states in analysis/uml/states.puml. */
    public static String title(ApplicationStatus status) {
        return switch (status) {
            case REGISTERED -> "Зареєстровано";
            case IN_REVIEW -> "На розгляді";
            case SUSPENDED -> "Без руху";
            case HEARING -> "Запрошено пояснити";
            case AWAITING_DECISION -> "На затвердженні";
            case APPROVED -> "Кошти погоджено";
            case REFUSED -> "Відмовлено";
            case CLOSED -> "Закрито";
        };
    }

    public static String finding(Finding finding) {
        return switch (finding) {
            case NOT_FOUND -> "Такого коду в ЄДР не знайдено.";
            case NOT_ACTIVE -> "Об'єднання не діє: стан у ЄДР не «зареєстровано».";
            case OTHER_LEGAL_FORM -> "За правовою формою в ЄДР це не ОСББ.";
            case OTHER_HEAD -> "Керівник у заяві та в ЄДР різний.";
        };
    }

    static String registered(Application application) {
        return "Заяву %s зареєстровано. Рішення буде не пізніше %s."
                .formatted(application.number(), day(application.decideBy()));
    }

    /** What the history says. It is read by auditors, so it names no applicant by name. */
    static final class History {
        static final String NO_ANSWER = "ЄДР не відповів. Запит повторюємо кожні 15 хвилин.";

        private History() {}

        static String registered(Application application) {
            return "Подано заяву. Номер %s, рішення не пізніше %s."
                    .formatted(application.number(), day(application.decideBy()));
        }

        static String answered(List<Finding> findings) {
            if (findings.isEmpty()) {
                return "ЄДР відповів, зауважень немає.";
            }
            return "ЄДР відповів. " + findings.stream().map(Wording::finding).collect(Collectors.joining(" "));
        }

        static String reviewed(Review review) {
            return switch (review) {
                case Review.Approve approve -> "Висновок: погодити.";
                case Review.Suspend suspend ->
                    "Висновок: залишити без руху. "
                            + suspend.defects().stream().map(Defect::what).collect(Collectors.joining(" "));
                case Review.Refuse refuse ->
                    "Висновок: відмовити. " + refuse.ground().text();
            };
        }
    }

    static String day(LocalDate day) {
        return DAY.format(day);
    }
}
