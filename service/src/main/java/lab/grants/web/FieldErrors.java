package lab.grants.web;

import jakarta.validation.ConstraintViolation;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import lab.grants.api.model.FieldError;
import lab.grants.api.model.FieldError.CodeEnum;
import org.jspecify.annotations.Nullable;
import org.springframework.context.MessageSourceResolvable;

/** Turns the violations of the contract into words for the applicant. */
final class FieldErrors {
    private static final String NO_LINKS = "Приберіть посилання: ці слова підуть і листом, а в листах їх не буває";

    /** What a field has to look like, by the last part of its path. */
    private static final Map<String, String> FORMATS = Map.of(
            "phone",
            "Вкажіть телефон у вигляді +380671234567",
            "email",
            "Вкажіть адресу пошти, наприклад osbb@example.com",
            "price",
            "Вкажіть ціну більшу за нуль, у гривнях з копійками, наприклад 185000.00",
            "identifier",
            "Вкажіть усі 32 цифри ідентифікатора, крапки між ними можна лишити",
            "what",
            NO_LINKS,
            "requirement",
            NO_LINKS,
            "howToFix",
            NO_LINKS,
            "text",
            NO_LINKS);

    private FieldErrors() {}

    static List<FieldError> of(Collection<? extends MessageSourceResolvable> violations) {
        return violations.stream()
                .map(org.springframework.validation.FieldError.class::cast)
                .map(FieldErrors::of)
                .sorted(Comparator.comparing(FieldError::getField))
                .toList();
    }

    static FieldError required(String field) {
        return new FieldError(field, CodeEnum.REQUIRED, "Заповніть це поле");
    }

    /** Most buildings may go without an identifier, so the applicant has to know why this one may not. */
    static FieldError unnamed(String building) {
        return new FieldError(
                building + ".identifier",
                CodeEnum.REQUIRED,
                "Ваше ОСББ уже отримувало кошти. Вкажіть ідентифікатор, щоб було видно, що це інший будинок");
    }

    static FieldError tooLong(String list, String message) {
        return new FieldError(list, CodeEnum.LENGTH, message);
    }

    static FieldError notAllowed(String field, String message) {
        return new FieldError(field, CodeEnum.NOT_ALLOWED, message);
    }

    private static FieldError of(org.springframework.validation.FieldError violation) {
        String field = violation.getField();
        ConstraintViolation<?> source = violation.unwrap(ConstraintViolation.class);
        Map<String, Object> limits = source.getConstraintDescriptor().getAttributes();
        return switch (String.valueOf(violation.getCode())) {
            case "NotNull" -> required(field);
            case "Pattern" -> new FieldError(field, CodeEnum.FORMAT, format(field));
            case "Size" -> size(field, violation.getRejectedValue(), limits);
            case "Min" -> new FieldError(field, CodeEnum.RANGE, "Найменше можливе значення: " + limits.get("value"));
            case "Max" -> new FieldError(field, CodeEnum.RANGE, "Найбільше можливе значення: " + limits.get("value"));
            case "PastOrPresent" -> new FieldError(field, CodeEnum.RANGE, "Цей день ще не настав");
            // A new kind of constraint in the contract needs words of its own.
            default -> throw new IllegalStateException("No words for " + violation.getCode());
        };
    }

    private static FieldError size(String field, @Nullable Object value, Map<String, Object> limits) {
        if (value instanceof Collection<?> list) {
            return list.isEmpty()
                    ? required(field)
                    : tooLong(field, "Рядків має бути не більше ніж " + limits.get("max"));
        }
        Object least = limits.get("min");
        String length = Integer.valueOf(0).equals(least) ? "" : "від " + least + " ";
        return new FieldError(field, CodeEnum.LENGTH, "Довжина: %sдо %s знаків".formatted(length, limits.get("max")));
    }

    private static String format(String field) {
        String name = field.substring(field.lastIndexOf('.') + 1);
        String format = FORMATS.get(name);
        if (format == null) {
            throw new IllegalStateException("No words for the format of " + name);
        }
        return format;
    }
}
