package lab.grants.stand;

import java.time.Duration;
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
    /** After a restart it goes on from where the history ends, or the past would lie in the future. */
    @Bean
    StandClock clock(JdbcClient db) {
        StandClock clock = new StandClock();
        db.sql("select max(happened_at) from history")
                .query(OffsetDateTime.class)
                .optional()
                .map(last -> Duration.between(Instant.now(), last.toInstant()))
                .filter(Duration::isPositive)
                .ifPresent(clock::forward);
        return clock;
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
