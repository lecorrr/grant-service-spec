package lab.grants.rules;

import java.io.Serializable;
import java.text.Normalizer;
import java.util.Locale;
import org.jspecify.annotations.Nullable;

/** A person's name as people type it. */
public record PersonName(
        String lastName, String firstName, @Nullable String middleName) implements Serializable {
    private static final Locale UKRAINIAN = Locale.of("uk");
    private static final String APOSTROPHES = "['’ʼ`´‘\"]";
    private static final String HYPHENS = "\\s*[\\-‐‑‒–—−]\\s*";
    private static final String LATIN = "ABCEHIKMOPTXYÏ";
    private static final String CYRILLIC = "АВСЕНІКМОРТХУЇ";

    /** RULE-03. The register keeps the last name apart, and the first and the middle name in one field. */
    public boolean isSameAs(String registryLastName, String registryFirstMiddleName) {
        return normal(lastName).equals(normal(registryLastName))
                && normal(firstMiddleName()).equals(normal(registryFirstMiddleName));
    }

    /** Must not get into the log, whoever prints it. */
    @Override
    public String toString() {
        return "PersonName[...]";
    }

    private String firstMiddleName() {
        return middleName == null ? firstName : firstName + " " + middleName;
    }

    /** What two spellings of one name have in common. */
    static String normal(String name) {
        String composed = Normalizer.normalize(name, Normalizer.Form.NFC).toUpperCase(UKRAINIAN);
        StringBuilder letters = new StringBuilder(composed.length());
        composed.codePoints().map(PersonName::cyrillic).forEach(letters::appendCodePoint);
        return letters.toString()
                .replaceAll(APOSTROPHES, "'")
                .replaceAll(HYPHENS, "-")
                .strip()
                .replaceAll("\\s+", " ");
    }

    private static int cyrillic(int letter) {
        int lookalike = LATIN.indexOf(letter);
        return lookalike < 0 ? letter : CYRILLIC.charAt(lookalike);
    }
}
