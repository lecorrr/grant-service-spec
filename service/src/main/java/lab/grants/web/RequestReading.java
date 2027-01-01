package lab.grants.web;

import com.fasterxml.jackson.annotation.Nulls;
import java.time.InstantSource;
import lab.grants.api.model.Meeting;
import lab.grants.rules.Kyiv;
import org.hibernate.validator.HibernateValidatorConfiguration;
import org.hibernate.validator.cfg.defs.PastOrPresentDef;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.jackson.autoconfigure.JsonMapperBuilderCustomizer;
import org.springframework.boot.validation.autoconfigure.ValidationConfigurationCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.deser.std.StdScalarDeserializer;
import tools.jackson.databind.module.SimpleModule;

/** What the contract cannot say about requests. The rest of the strictness is in application.yaml. */
@Configuration(proxyBeanMethods = false)
class RequestReading {
    @Bean
    JsonMapperBuilderCustomizer textWithoutBlanks() {
        return mapper -> mapper.addModule(new SimpleModule().addDeserializer(String.class, new Text()))
                .changeDefaultNullHandling(nulls -> nulls.withContentNulls(Nulls.FAIL));
    }

    /** A meeting that has not taken place yet has decided nothing. "Yet" is the day in Kyiv. */
    @Bean
    ValidationConfigurationCustomizer meetingsInThePast(InstantSource clock) {
        return configuration -> {
            HibernateValidatorConfiguration validator = (HibernateValidatorConfiguration) configuration;
            validator.clockProvider(() -> clock.withZone(Kyiv.ZONE));
            var mapping = validator.createConstraintMapping();
            mapping.type(Meeting.class).getter("heldOn").constraint(new PastOrPresentDef());
            mapping.type(lab.grants.api.v1.model.Meeting.class).getter("heldOn").constraint(new PastOrPresentDef());
            validator.addMapping(mapping);
        };
    }

    /** Text comes without the blanks around it, and text of nothing but blanks is no text. */
    private static final class Text extends StdScalarDeserializer<String> {
        Text() {
            super(String.class);
        }

        @Override
        public @Nullable String deserialize(JsonParser parser, DeserializationContext context) {
            if (!parser.hasToken(JsonToken.VALUE_STRING)) {
                return (String) context.handleUnexpectedToken(String.class, parser);
            }
            String text = parser.getString().strip();
            if (!text.codePoints().allMatch(Text::isWritten)) {
                return (String) context.handleWeirdStringValue(String.class, "", "invisible or broken characters");
            }
            return text.isEmpty() ? null : text;
        }

        /** Nobody types the others, and PostgreSQL refuses some of them. */
        private static boolean isWritten(int codePoint) {
            return switch (Character.getType(codePoint)) {
                case Character.CONTROL -> codePoint == '\n' || codePoint == '\r' || codePoint == '\t';
                case Character.SURROGATE -> false;
                default -> true;
            };
        }
    }
}
