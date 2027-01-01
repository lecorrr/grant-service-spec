package lab.grants.stand;

import java.time.Instant;
import java.time.OffsetDateTime;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;

@Configuration(proxyBeanMethods = false)
@Profile("stand")
class Stand {
    /** A Monday morning in Kyiv, a month before the new order. Terms depend on the day of the week. */
    private static final Instant FIRST_DAY = Instant.parse("2027-02-01T07:00:00Z");

    /** After a restart it goes on from where the history ends. */
    @Bean
    StandClock clock(JdbcClient db) {
        return new StandClock(db.sql("select max(happened_at) from history")
                .query(OffsetDateTime.class)
                .optional()
                .map(OffsetDateTime::toInstant)
                .orElse(FIRST_DAY));
    }

    @Bean
    StandTokens tokens() {
        return new StandTokens();
    }

    @Bean
    @Order(0)
    SecurityFilterChain standOpenToEveryone(HttpSecurity http) {
        return http.securityMatcher("/stand/**")
                .authorizeHttpRequests(paths -> paths.requestMatchers(HttpMethod.POST, "/stand/sign-in", "/stand/clock")
                        .permitAll()
                        .anyRequest()
                        .denyAll())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .csrf(AbstractHttpConfigurer::disable)
                .build();
    }
}
