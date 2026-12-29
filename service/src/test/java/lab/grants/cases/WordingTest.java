package lab.grants.cases;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;
import lab.grants.cases.Review.Defect;
import lab.grants.cases.Review.DefectCode;
import lab.grants.rules.Money;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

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
        String text = Wording.defects(
                "ДЗ-2027-000123",
                List.of(
                        new Defect(DefectCode.HEAD, "Керівник інший.", "заяву подає керівник.", "оновіть дані в ЄДР."),
                        new Defect(DefectCode.MEETING, "Немає номера.", "протокол має номер.", "допишіть його.")),
                LocalDate.of(2027, 3, 25));

        assertThat(text).isEqualTo("""
                Заяву ДЗ-2027-000123 залишено без руху, бо в ній є недоліки.
                1. Керівник інший. Вимога: заяву подає керівник. Як виправити: оновіть дані в ЄДР.
                2. Немає номера. Вимога: протокол має номер. Як виправити: допишіть його.
                Виправити заяву можна до 25 березня 2027 включно, і доти строк рішення не йде. Якщо її не виправити, \
                заяву буде закрито, але ви зможете подати нову.
                """ + Wording.HOW_TO_APPEAL);
    }
}
