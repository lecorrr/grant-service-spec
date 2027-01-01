package lab.grants.cases;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import lab.grants.cases.Review.Defect;
import lab.grants.cases.Review.DefectCode;
import lab.grants.cases.Review.Ground;
import lab.grants.cases.Review.GroundCode;
import lab.grants.rules.ApplicationStatus;
import lab.grants.rules.Money;
import lab.testkit.LettersContract;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class WordingTest {
    @Test
    void daysAndSumsAreWrittenAsInUkraine() {
        assertThat(Wording.day(LocalDate.of(2027, 1, 28))).isEqualTo("28 січня 2027");
        assertThat(Wording.day(LocalDate.of(2027, 8, 1))).isEqualTo("1 серпня 2027");
        assertThat(Wording.sum(new Money(33_950_000))).isEqualTo("339\u00a0500 грн");
        assertThat(Wording.sum(new Money(0))).isEqualTo("0 грн");
    }

    @Test
    @DisplayName("AC-09.1 Every defect comes with the requirement and the way to correct it")
    void defectsAreNumbered() {
        Notice notice = Wording.defects(
                "ДЗ-2027-000123",
                List.of(
                        new Defect(
                                DefectCode.HEAD,
                                null,
                                "Керівник інший.",
                                "заяву подає керівник.",
                                "оновіть дані в ЄДР."),
                        new Defect(DefectCode.MEETING, null, "Немає номера.", "протокол має номер.", "допишіть його.")),
                buildings(1),
                LocalDate.of(2027, 3, 25));

        assertThat(notice.text()).isEqualTo("""
                Заяву ДЗ-2027-000123 залишено без руху, бо в ній є недоліки.
                1. Керівник інший. Вимога: заяву подає керівник. Як виправити: оновіть дані в ЄДР.
                2. Немає номера. Вимога: протокол має номер. Як виправити: допишіть його.
                Виправити заяву можна до 25 березня 2027 включно, і доти строк рішення не йде. Якщо її не виправити, \
                заяву буде закрито, але ви зможете подати нову.
                """ + Wording.HOW_TO_APPEAL);
    }

    @Test
    @DisplayName("AC-23.3 With several buildings a defect says which one it is about, and with one it need not")
    void defectsNameTheirBuildings() {
        Review.Suspend suspend = new Review.Suspend(List.of(
                new Defect(DefectCode.HEAD, null, "Керівник інший.", "Вимога.", "Порада."),
                new Defect(DefectCode.BUILDING, identifier(2), "Номер анульовано.", "Вимога.", "Порада.")));

        assertThat(Wording.defects("ДЗ-2027-000123", suspend.defects(), buildings(3), LocalDate.of(2027, 3, 25))
                        .text())
                .contains("\n1. Керівник інший. Вимога", "\n2. вул. Прикладна, 2. Номер анульовано. Вимога");
        assertThat(Wording.History.reviewed(suspend, buildings(3)))
                .isEqualTo("Висновок: залишити без руху. Керівник інший. вул. Прикладна, 2. Номер анульовано.");
        assertThat(Wording.History.reviewed(suspend, buildings(2).subList(1, 2)))
                .isEqualTo("Висновок: залишити без руху. Керівник інший. Номер анульовано.");
    }

    private static List<Submission.Building> buildings(int number) {
        return IntStream.rangeClosed(1, number)
                .mapToObj(i -> building(identifier(i), "вул. Прикладна, " + i))
                .toList();
    }

    private static Submission.Building building(String identifier, String address) {
        return new Submission.Building(identifier, address, 9, 144, 4, List.of());
    }

    private static String identifier(int number) {
        return "%032d".formatted(number);
    }

    @ParameterizedTest
    @DisplayName(
            "AC-10.4 AC-10.6 An invitation says what becomes of the term, and promises no day that will not be kept")
    @CsvSource({
        "GRANTED,  2027-04-15, 'Рішення буде не пізніше 15 квітня 2027: строк подовжено, щоб ви встигли пояснити.'",
        "USED,     2027-04-15, 'Рішення, як і раніше, буде не пізніше 15 квітня 2027.'",
        "TOO_LATE, 2027-03-16, 'Рішення, як і раніше, буде не пізніше 16 березня 2027.'",
        "TOO_LATE, 2027-03-15, 'Строк рішення, 15 березня 2027, закінчується раніше, ніж ваш час пояснити. "
                + "Агенція чекатиме на вас, тому може запізнитися.'",
    })
    void invitationTellsTheTerm(Extension extension, LocalDate decideBy, String sentence) {
        Ground ground = new Ground(GroundCode.NOT_ACTIVE, "Об'єднання не діє.");

        Notice notice = Wording.invitation("ДЗ-2027-000123", ground, LocalDate.of(2027, 3, 15), decideBy, extension);

        assertThat(notice.text()).endsWith("вирішить за тим, що вже є у справі. " + sentence);
        assertThat(notice.actBy()).isEqualTo("2027-03-15");
    }

    /** Every notice, with the longest words that the contract lets a specialist write. */
    @Test
    @DisplayName("AC-18.4 The agency's own words have no links, and all of them fit into a letter")
    void noticesFitIntoLetters() {
        String number = "ДЗ-2027-000123";
        LocalDate day = LocalDate.of(2027, 9, 30);
        List<Submission.Building> buildings = IntStream.rangeClosed(1, 10)
                .mapToObj(i -> building(identifier(i), "щ".repeat(300)))
                .toList();
        List<Decision.FundedBuilding> funded = buildings.stream()
                .map(building -> new Decision.FundedBuilding(
                        building.identifier(), building.address(), new Money(999_999_999_900L)))
                .toList();
        List<Defect> defects = Arrays.stream(DefectCode.values())
                .flatMap(code -> code.isAboutABuilding()
                        ? buildings.stream().map(building -> longest(code, building.identifier()))
                        : Stream.of(longest(code, null)))
                .toList();
        Ground ground = new Ground(GroundCode.FALSE_DATA, "щ".repeat(2000));

        Application application =
                new Application(new UUID(0, 1), number, "99000012", ApplicationStatus.REGISTERED, day, day, null, null);

        assertThat(List.of(
                        Wording.registered(application),
                        Wording.defects(number, defects, buildings, day),
                        Wording.invitation(number, ground, day, day, Extension.TOO_LATE),
                        Wording.decision(number, new Decision.Approved("Р-2027-000123", day, funded)),
                        Wording.decision(number, new Decision.Refused("Р-2027-000124", day, ground)),
                        Wording.closed(number, day),
                        Wording.countedAgain(number, new LaterTerms(day, day, day))))
                .allSatisfy(notice -> {
                    assertThat(notice.text())
                            .hasSizeLessThanOrEqualTo(longest("text"))
                            .doesNotContain("://", "www.");
                    assertThat(notice.subject())
                            .startsWith("Заява " + number)
                            .hasSizeLessThanOrEqualTo(longest("subject"))
                            .doesNotContain("\n");
                });
    }

    private static Defect longest(DefectCode code, @Nullable String building) {
        return new Defect(code, building, "щ".repeat(1000), "щ".repeat(1000), "щ".repeat(1000));
    }

    private static int longest(String field) {
        int limit = LettersContract.schema("LetterRequested")
                .at("/properties/" + field + "/maxLength")
                .asInt();
        assertThat(limit).isPositive();
        return limit;
    }
}
