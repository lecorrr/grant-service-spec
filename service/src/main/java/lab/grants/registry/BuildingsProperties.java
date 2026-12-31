package lab.grants.registry;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.net.URI;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * How to reach the buildings register and how long to wait for it.
 *
 * @param url where the agency's own security server takes questions in REST
 * @param answerTimeout for the whole answer, not for its first byte
 * @param interval how long after a question the next one may go out
 * @param operation the service of the register, with its version
 */
@Validated
@ConfigurationProperties("grants.buildings")
record BuildingsProperties(
        @NotNull URI url,
        @NotNull Duration answerTimeout,
        @NotNull Duration interval,
        @NotNull @Valid Subsystem client,
        @NotNull @Valid Subsystem service,
        @NotBlank String operation) {}
