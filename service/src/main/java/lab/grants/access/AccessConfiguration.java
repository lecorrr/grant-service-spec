package lab.grants.access;

import static org.springframework.http.HttpMethod.GET;
import static org.springframework.http.HttpMethod.POST;

import java.util.stream.Stream;
import lab.grants.api.AgencyApi;
import lab.grants.api.ApplicantApi;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.web.servlet.HandlerExceptionResolver;

/**
 * Whatever is not named here is closed. Whoever checks the tokens is a bean of the environment: the stand has its own,
 * and a service without one does not start.
 */
@Configuration(proxyBeanMethods = false)
class AccessConfiguration {
    private static final String ENGINE = "/operaton/api/engine/engine/default";
    private static final String QUESTIONS = "/{of:process-instance|variable-instance|task|external-task|job|group}";

    /**
     * Cockpit has its own sign-in and its own protection against forged requests. It asks some of its questions with
     * POST. Whatever changes something stays closed: a task completed there would go round the rules of the desks.
     */
    @Bean
    @Order(1)
    SecurityFilterChain cockpit(HttpSecurity http) {
        return http.securityMatcher("/operaton/**")
                .authorizeHttpRequests(paths -> paths.requestMatchers(
                                GET,
                                "/operaton/app/cockpit/**",
                                "/operaton/lib/**",
                                "/operaton/assets/**",
                                "/operaton/api/cockpit/**",
                                "/operaton/api/engine/**",
                                "/operaton/api/admin/auth/user/default")
                        .permitAll()
                        .requestMatchers(
                                POST,
                                "/operaton/api/admin/auth/user/default/login/cockpit",
                                "/operaton/api/admin/auth/user/default/logout",
                                "/operaton/api/cockpit/plugin/**",
                                ENGINE + QUESTIONS,
                                ENGINE + QUESTIONS + "/count",
                                ENGINE + "/history" + QUESTIONS + "/count")
                        .permitAll()
                        .anyRequest()
                        .denyAll())
                // 401 would tell Cockpit that its own session is over.
                .exceptionHandling(
                        errors -> errors.authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.FORBIDDEN)))
                .csrf(AbstractHttpConfigurer::disable)
                .headers(AbstractHttpConfigurer::disable)
                .build();
    }

    /** A token comes with every request and never by itself, so there is nothing to forge and no session to keep. */
    @Bean
    @Order(2)
    SecurityFilterChain api(
            HttpSecurity http, @Qualifier("handlerExceptionResolver") HandlerExceptionResolver problems) {
        AuthenticationEntryPoint unauthenticated =
                (request, response, e) -> problems.resolveException(request, response, null, e);
        AccessDeniedHandler forbidden = (request, response, e) -> problems.resolveException(request, response, null, e);
        return http.authorizeHttpRequests(paths -> paths.requestMatchers(
                                POST,
                                inEveryVersion(
                                        ApplicantApi.PATH_SUBMIT_APPLICATION,
                                        ApplicantApi.PATH_CORRECT_APPLICATION,
                                        ApplicantApi.PATH_EXPLAIN))
                        .hasRole(Role.APPLICANT.name())
                        // Only version 2 knows it.
                        .requestMatchers(POST, ApplicantApi.PATH_WITHDRAW_APPLICATION)
                        .hasRole(Role.APPLICANT.name())
                        .requestMatchers(
                                GET,
                                inEveryVersion(
                                        ApplicantApi.PATH_LIST_OWN_APPLICATIONS, ApplicantApi.PATH_GET_APPLICATION))
                        .hasRole(Role.APPLICANT.name())
                        .requestMatchers(POST, inEveryVersion(AgencyApi.PATH_REVIEW_APPLICATION))
                        .hasRole(Role.SPECIALIST.name())
                        .requestMatchers(POST, inEveryVersion(AgencyApi.PATH_DECIDE))
                        .hasRole(Role.HEAD.name())
                        .requestMatchers(GET, inEveryVersion(AgencyApi.PATH_LIST_WORK_ITEMS, AgencyApi.PATH_GET_CASE))
                        .hasAnyRole(Role.SPECIALIST.name(), Role.HEAD.name())
                        .requestMatchers(GET, "/actuator/health/readiness", "/actuator/health/neighbours")
                        .permitAll()
                        .anyRequest()
                        .denyAll())
                .oauth2ResourceServer(server -> server.opaqueToken(Customizer.withDefaults())
                        .authenticationEntryPoint(unauthenticated)
                        .accessDeniedHandler(forbidden))
                .exceptionHandling(errors ->
                        errors.authenticationEntryPoint(unauthenticated).accessDeniedHandler(forbidden))
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .csrf(AbstractHttpConfigurer::disable)
                .build();
    }

    /** Who may do something does not depend on the version that it is asked in. */
    private static String[] inEveryVersion(String... paths) {
        return Stream.of(paths)
                .flatMap(path -> Stream.of(path, path.replace("/api/v2/", "/api/v1/")))
                .toArray(String[]::new);
    }
}
