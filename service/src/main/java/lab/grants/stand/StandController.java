package lab.grants.stand;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import lab.grants.access.Caller;
import lab.grants.access.Role;
import org.jspecify.annotations.Nullable;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.core.DefaultOAuth2AuthenticatedPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** Signs anybody in as anybody, without a password. Version 0.4 puts a real sign-in in its place. */
@RestController
@Profile("stand")
class StandController {
    private record Employee(String login, String fullName, List<Role> roles) {}

    private static final List<Employee> EMPLOYEES = List.of(
            new Employee("ilnytskyi", "Тарас Ільницький", List.of(Role.SPECIALIST)),
            new Employee("verbytskyi", "Роман Вербицький", List.of(Role.HEAD)),
            // Stands in for the head of the department, and reviews applications as well.
            new Employee("kindrat", "Марта Кіндрат", List.of(Role.SPECIALIST, Role.HEAD)));

    record SignIn(
            @Nullable String associationCode, @Nullable String staff) {}

    record SignedIn(String token) {}

    record Forward(@Min(1) int days) {}

    record Now(Instant now) {}

    private final StandTokens tokens;
    private final StandClock clock;

    StandController(StandTokens tokens, StandClock clock) {
        this.tokens = tokens;
        this.clock = clock;
    }

    @PostMapping("/stand/sign-in")
    SignedIn signIn(@RequestBody SignIn who) {
        String code = who.associationCode();
        if (code != null && code.matches("\\d{8}")) {
            return signedIn(code, Map.of(Caller.ASSOCIATION_CODE, code), List.of(Role.APPLICANT));
        }
        return EMPLOYEES.stream()
                .filter(employee -> employee.login().equals(who.staff()))
                .findFirst()
                .map(employee ->
                        signedIn(employee.login(), Map.of(Caller.FULL_NAME, employee.fullName), employee.roles))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST));
    }

    @PostMapping("/stand/clock")
    Now forward(@Valid @RequestBody Forward forward) {
        clock.forward(Duration.ofDays(forward.days()));
        return new Now(clock.instant());
    }

    private SignedIn signedIn(String name, Map<String, Object> attributes, List<Role> roles) {
        List<GrantedAuthority> authorities = roles.stream().map(Role::authority).toList();
        return new SignedIn(tokens.issue(new DefaultOAuth2AuthenticatedPrincipal(name, attributes, authorities)));
    }
}
