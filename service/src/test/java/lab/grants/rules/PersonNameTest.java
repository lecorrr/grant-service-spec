package lab.grants.rules;

import static org.assertj.core.api.Assertions.assertThat;

import java.text.Normalizer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class PersonNameTest {
    @ParameterizedTest
    @DisplayName("AC-04.1 capitals, spaces, apostrophes, hyphens and Latin lookalikes make no difference")
    @CsvSource(
            quoteCharacter = '|',
            value = {
                "Дем'янчук, Олена, Петрівна, ДЕМ’ЯНЧУК, ОЛЕНА ПЕТРІВНА",
                "Дем`янчук, Олена, Петрівна, ДЕМʼЯНЧУК, ОЛЕНА ПЕТРІВНА",
                "Дем\"янчук, Олена, Петрівна, ДЕМ´ЯНЧУК, ОЛЕНА ПЕТРІВНА",
                "Дем‘янчук, Олена, Петрівна, ДЕМ'ЯНЧУК, ОЛЕНА   ПЕТРІВНА",
                "Iваненко, Iгор, Iванович, ІВАНЕНКО, ІГОР ІВАНОВИЧ",
                "Їжак, Марко, Гнатович, ÏЖАК, МАРКО ГНАТОВИЧ",
                "Нечуй - Левицький, Іван, Семенович, НЕЧУЙ-ЛЕВИЦЬКИЙ, ІВАН СЕМЕНОВИЧ",
                "Нечуй–Левицький, Іван, Семенович, НЕЧУЙ—ЛЕВИЦЬКИЙ, ІВАН СЕМЕНОВИЧ",
            })
    void same(String last, String first, String middle, String registryLast, String registryFirstMiddle) {
        assertThat(new PersonName(last, first, middle).isSameAs(registryLast, registryFirstMiddle))
                .isTrue();
    }

    @ParameterizedTest
    @DisplayName("AC-04.2 another last, first or middle name is a difference")
    @CsvSource({
        "Гнатюк, Леся, Остапівна, ІГНАТЮК, ЛЕСЯ ОСТАПІВНА",
        "Гнатюк, Олена, Остапівна, ГНАТЮК, ЛЕСЯ ОСТАПІВНА",
        "Гнатюк, Леся, Петрівна, ГНАТЮК, ЛЕСЯ ОСТАПІВНА",
        "Гнатюк, Леся, , ГНАТЮК, ЛЕСЯ ОСТАПІВНА",
        "Гринь, Леся, Остапівна, ГРИН, ЛЕСЯ ОСТАПІВНА",
    })
    void different(String last, String first, String middle, String registryLast, String registryFirstMiddle) {
        assertThat(new PersonName(last, first, middle).isSameAs(registryLast, registryFirstMiddle))
                .isFalse();
    }

    @Test
    void somePeopleHaveNoMiddleName() {
        assertThat(new PersonName("Коваль", "Анна", null).isSameAs("КОВАЛЬ", "АННА"))
                .isTrue();
    }

    @ParameterizedTest
    @DisplayName("AC-04.1 a letter typed as two signs is the same letter")
    @ValueSource(strings = {"Йосипенко", "Їжак"})
    void composed(String name) {
        String twoSigns = Normalizer.normalize(name, Normalizer.Form.NFD);

        assertThat(twoSigns).isNotEqualTo(name);
        assertThat(PersonName.normal(twoSigns)).isEqualTo(PersonName.normal(name));
    }

    @Test
    void everyLatinLookalikeBecomesItsUkrainianLetter() {
        assertThat(PersonName.normal("ABCEHIKMOPTXYÏ")).isEqualTo("АВСЕНІКМОРТХУЇ");
        assertThat(PersonName.normal("D")).isEqualTo("D");
    }

    /** Log messages and exceptions print whatever they are given. */
    @Test
    void doesNotPrintThePerson() {
        assertThat(new PersonName("Гнатюк", "Леся", "Остапівна")).hasToString("PersonName[...]");
    }
}
