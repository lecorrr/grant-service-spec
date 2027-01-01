package lab.grants.cases;

import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import lab.grants.cases.Decision.FundedBuilding;
import lab.grants.cases.Review.Defect;
import lab.grants.cases.Review.Ground;
import lab.grants.rules.ApplicationStatus;
import lab.grants.rules.Money;
import org.jspecify.annotations.Nullable;

/** Every sentence the service writes to people, in one place. */
public final class Wording {
    static final String APPLICANT = "заявник";
    static final String SYSTEM = "система";

    /** Without it no complaint is ever too late (the law on administrative procedure, article 80). */
    public static final String HOW_TO_APPEAL = "Якщо ви не згодні, можете протягом 30 календарних днів подати скаргу до"
            + " комісії агенції з розгляду скарг або протягом шести місяців звернутися до адміністративного суду.";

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
            case WITHDRAWN -> "Відкликано";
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

    public static String finding(BuildingFinding finding) {
        return switch (finding) {
            case FLOORS_NOT_CONFIRMED -> "Поверхи не підтверджено реєстром будівель.";
            case OTHER_FLOORS -> "Поверхів у реєстрі будівель інша кількість.";
            case BUILDING_NOT_FOUND -> "Такого ідентифікатора в реєстрі будівель немає.";
            case BUILDING_CANCELLED -> "Ідентифікатор будинку анульовано.";
        };
    }

    static Notice registered(Application application) {
        String number = application.number();
        return new Notice(
                subject(number, "зареєстровано"),
                "Заяву %s зареєстровано. Рішення буде не пізніше %s.".formatted(number, day(application.decideBy())),
                null);
    }

    static Notice defects(
            String number, List<Defect> defects, List<Submission.Building> buildings, LocalDate correctBy) {
        String list = IntStream.range(0, defects.size())
                .mapToObj(i -> "%d. %s Вимога: %s Як виправити: %s"
                        .formatted(
                                i + 1,
                                what(defects.get(i), buildings),
                                defects.get(i).requirement(),
                                defects.get(i).howToFix()))
                .collect(Collectors.joining("\n"));
        String text = """
                Заяву %s залишено без руху, бо в ній є недоліки.
                %s
                Виправити заяву можна до %s включно, і доти строк рішення не йде. Якщо її не виправити, заяву буде \
                закрито, але ви зможете подати нову.
                %s""".formatted(number, list, day(correctBy), HOW_TO_APPEAL);
        return new Notice(subject(number, "виправте недоліки"), text, correctBy);
    }

    /** With the address in front, if the defect could be about more than one building. */
    private static String what(Defect defect, List<Submission.Building> buildings) {
        String where = buildings.size() == 1
                ? ""
                : buildings.stream()
                        .filter(building -> Objects.equals(building.identifier(), defect.building()))
                        .map(building -> building.address() + ". ")
                        .collect(Collectors.joining());
        return where + defect.what();
    }

    /** Articles 17 and 34 want both: what silence means, and why the term is longer now. */
    static Notice invitation(
            String number, Ground ground, LocalDate explainBy, LocalDate decideBy, Extension extension) {
        String text = """
                За заявою %s агенція має намір відмовити. Підстава: %s
                Якщо ви не згодні або хочете щось додати, надішліть пояснення до %s включно. Якщо їх не буде, агенція \
                вирішить за тим, що вже є у справі. %s""".formatted(number, ground.text(), day(explainBy), whenDecided(explainBy, decideBy, extension));
        return new Notice(subject(number, "агенція має намір відмовити"), text, explainBy);
    }

    private static String whenDecided(LocalDate explainBy, LocalDate decideBy, Extension extension) {
        if (extension == Extension.GRANTED) {
            return "Рішення буде не пізніше %s: строк подовжено, щоб ви встигли пояснити.".formatted(day(decideBy));
        }
        if (decideBy.isAfter(explainBy)) {
            return "Рішення, як і раніше, буде не пізніше %s.".formatted(day(decideBy));
        }
        return "Строк рішення, %s, закінчується раніше, ніж ваш час пояснити. Агенція чекатиме на вас, тому може запізнитися."
                .formatted(day(decideBy));
    }

    static Notice decision(String number, Decision decision) {
        String text = switch (decision) {
            case Decision.Approved approved ->
                "За заявою %s видано рішення %s: погодити кошти, %s."
                                .formatted(number, approved.number(), sum(approved.amount()))
                        + shares(approved.buildings());
            case Decision.Refused refused ->
                """
                За заявою %s видано рішення %s: відмовити. Підстава: %s
                Ви можете подати нову заяву. %s""".formatted(number, refused.number(), refused.ground().text(), HOW_TO_APPEAL);
        };
        return new Notice(subject(number, "видано рішення"), text, null);
    }

    private static String shares(List<FundedBuilding> buildings) {
        return buildings.size() == 1
                ? ""
                : buildings.stream()
                        .map(building -> "\n%s: %s.".formatted(building.address(), sum(building.amount())))
                        .collect(Collectors.joining());
    }

    static Notice closed(String number, LocalDate correctBy) {
        String text = "Заяву %s закрито, бо до %s недоліків не виправлено. Ви можете подати нову заяву. %s"
                .formatted(number, day(correctBy), HOW_TO_APPEAL);
        return new Notice(subject(number, "закрито"), text, null);
    }

    /** Withdrawing is final and needs no more than a sign-in, so whoever did not do it has to learn of it. */
    static Notice withdrawn(String number) {
        String text = """
                Заяву %s відкликано, справу закрито. Нову заяву можна подати будь-коли.
                Якщо відкликали її не ви, повідомте агенцію.""".formatted(number);
        return new Notice(subject(number, "відкликано"), text, null);
    }

    static Notice countedAgain(String number, LaterTerms later) {
        String text = "Ми ще раз порахували строки за заявою %s за календарем робочих днів. %s"
                .formatted(number, sentences(later));
        LocalDate actBy = later.correctBy() == null ? later.explainBy() : later.correctBy();
        return new Notice(subject(number, "строк став довшим"), text, actBy);
    }

    private static String sentences(LaterTerms later) {
        return Stream.of(
                        sentence("Виправити заяву можна до %s включно.", later.correctBy()),
                        sentence("Надіслати пояснення можна до %s включно.", later.explainBy()),
                        sentence("Рішення буде не пізніше %s.", later.decideBy()))
                .flatMap(Optional::stream)
                .collect(Collectors.joining(" "));
    }

    private static Optional<String> sentence(String text, @Nullable LocalDate day) {
        return Optional.ofNullable(day).map(given -> text.formatted(day(given)));
    }

    private static String subject(String number, String what) {
        return "Заява %s: %s".formatted(number, what);
    }

    /** What the history says. It is read by auditors, so it names no applicant by name. */
    static final class History {
        static final String NO_ANSWER = "ЄДР не відповів. Запит повторюємо кожні 15 хвилин.";
        static final String NO_ANSWER_ABOUT_THE_BUILDING =
                "Реєстр будівель не відповів. Запит повторюємо кожні 15 хвилин, але не довше доби.";
        static final String EXPLAINED = "Надіслано пояснення.";
        static final String WITHDRAWN = "Заяву відкликано.";
        static final String NOT_EXPLAINED = "Строк для пояснень минув, заявник їх не надав.";
        static final String RETURNED = "Заяву повернуто спеціалістові.";
        static final String TOLD_THE_DECISION = "Заявника повідомлено про рішення.";

        private History() {}

        static String registered(Application application) {
            return "Подано заяву. Номер %s, рішення не пізніше %s."
                    .formatted(application.number(), day(application.decideBy()));
        }

        static String answered(List<Finding> findings) {
            return answered("ЄДР", findings.stream().map(Wording::finding));
        }

        /** @param address is there if the application has more than one building */
        static String askedAboutBuilding(
                @Nullable String address, BuildingOutcome outcome, List<BuildingFinding> findings) {
            Stream<String> remarks = findings.stream().map(Wording::finding);
            String text = switch (outcome) {
                case NOT_ASKED -> "Ідентифікатора будинку в заяві немає. " + all(remarks);
                case SILENT -> "Реєстр будівель не відповідав добу. " + all(remarks);
                case NOT_FOUND, CANCELLED, FOUND -> answered("Реєстр будівель", remarks);
            };
            return address == null ? text : address + ". " + text;
        }

        private static String answered(String register, Stream<String> remarks) {
            String all = all(remarks);
            return register + " відповів" + (all.isEmpty() ? ", зауважень немає." : ". " + all);
        }

        private static String all(Stream<String> remarks) {
            return remarks.collect(Collectors.joining(" "));
        }

        static String reviewed(Review review, List<Submission.Building> buildings) {
            return switch (review) {
                case Review.Approve approve -> "Висновок: погодити.";
                case Review.Suspend suspend ->
                    "Висновок: залишити без руху. "
                            + suspend.defects().stream()
                                    .map(defect -> what(defect, buildings))
                                    .collect(Collectors.joining(" "));
                case Review.Refuse refuse ->
                    "Висновок: відмовити. " + refuse.ground().text();
            };
        }

        static String suspended(LocalDate correctBy) {
            return "Заявника повідомлено про недоліки. Виправити можна до %s, строк рішення зупинено."
                    .formatted(day(correctBy));
        }

        static String toldLate(LocalDate suspendBy) {
            return "Про недоліки закон велів написати не пізніше %s.".formatted(day(suspendBy));
        }

        static String corrected(LocalDate suspendedOn, LocalDate correctedOn, LocalDate decideBy) {
            return "Заяву виправлено. Днів без руху: %d. Рішення не пізніше %s."
                    .formatted(ChronoUnit.DAYS.between(suspendedOn, correctedOn), day(decideBy));
        }

        static String invited(LocalDate explainBy, LocalDate decideBy, Extension extension) {
            String term = switch (extension) {
                case GRANTED -> "Строк рішення подовжено до %s.";
                case USED -> "Строк рішення вже подовжували, тож він лишається: %s.";
                case TOO_LATE -> "Запрошення запізнилося, тому строк рішення не подовжено: %s.";
            };
            return "Заявника запрошено пояснити до %s. ".formatted(day(explainBy)) + term.formatted(day(decideBy));
        }

        static String closed(LocalDate correctBy) {
            return "Заяву закрито: недоліків не виправлено до %s.".formatted(day(correctBy));
        }

        static String decided(Decision decision) {
            return switch (decision) {
                case Decision.Approved approved ->
                    "Затверджено рішення %s: погодити %s.".formatted(approved.number(), sum(approved.amount()));
                case Decision.Refused refused -> "Затверджено рішення %s: відмовити.".formatted(refused.number());
            };
        }

        static String countedAgain(LaterTerms later) {
            return "Строки пораховано ще раз. " + sentences(later);
        }

        static String reminded(LocalDate decideBy) {
            return "Нагадування про строк: рішення не пізніше %s.".formatted(day(decideBy));
        }
    }

    static String day(LocalDate day) {
        return DAY.format(day);
    }

    /** The programme pays whole hryvnias. */
    static String sum(Money amount) {
        return NumberFormat.getIntegerInstance(UKRAINIAN).format(amount.kopecks() / 100) + " грн";
    }
}
