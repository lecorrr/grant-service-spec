package lab.grants.registry;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.net.URI;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * How to reach the register and how long to wait for it.
 *
 * @param url the agency's own security server, which signs and encrypts
 * @param token from the owner of the register
 * @param answerTimeout for the whole answer, not for its first byte
 * @param interval how long after a question the next one may go out
 */
@Validated
@ConfigurationProperties("grants.edr")
public record EdrProperties(
        @NotNull URI url,
        @NotBlank String token,
        @NotNull Duration answerTimeout,
        @NotNull Duration interval,
        @NotNull @Valid Subsystem client,
        @NotNull @Valid Subsystem service) {

    /** An address in Trembita. */
    public record Subsystem(
            @NotBlank String instance,
            @NotBlank String memberClass,
            @NotBlank String memberCode,
            @NotBlank String subsystemCode) {}

    @Override
    public String toString() {
        return "EdrProperties[url=" + url + "]";
    }
}
