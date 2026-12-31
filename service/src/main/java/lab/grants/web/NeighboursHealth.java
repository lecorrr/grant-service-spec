package lab.grants.web;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import lab.grants.cases.Contact;
import lab.grants.cases.Neighbours;
import lab.grants.rules.Kyiv;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** /actuator/health/neighbours, for whoever is on duty. How to read it: analysis/duty.md. */
@Configuration(proxyBeanMethods = false)
class NeighboursHealth {
    @Bean
    HealthIndicator edrHealthIndicator(Neighbours neighbours) {
        return () -> health(neighbours.edr());
    }

    @Bean
    HealthIndicator buildingsHealthIndicator(Neighbours neighbours) {
        return () -> health(neighbours.buildings());
    }

    @Bean
    HealthIndicator lettersHealthIndicator(Neighbours neighbours) {
        return () -> health(neighbours.letters());
    }

    private static Health health(Contact contact) {
        return switch (contact) {
            case Contact.Answers(Instant last) ->
                Health.up().withDetail("lastAnswer", onTheClock(last)).build();
            case Contact.Silent(Instant since, UUID request, String error) ->
                Health.down()
                        .withDetail("silentSince", onTheClock(since))
                        .withDetail("request", request)
                        .withDetail("error", error)
                        .build();
            case Contact.Unknown() -> Health.unknown().build();
        };
    }

    /** As the clock on the wall shows it: this is read out over the telephone. */
    private static OffsetDateTime onTheClock(Instant moment) {
        return moment.truncatedTo(ChronoUnit.SECONDS).atZone(Kyiv.ZONE).toOffsetDateTime();
    }
}
