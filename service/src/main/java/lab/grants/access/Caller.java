package lab.grants.access;

import java.util.Objects;
import lab.grants.cases.Staff;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.core.OAuth2AuthenticatedPrincipal;
import org.springframework.stereotype.Component;

/** Who sent the request, as the token says. What the request itself claims about that does not count. */
@Component
public class Caller {
    /** The attributes that whoever issues the tokens has to put into them. */
    public static final String ASSOCIATION_CODE = "association_code";

    public static final String FULL_NAME = "name";

    /** What the token is for: an association by its code, an employee by the name that they sign in with. */
    public String name() {
        return principal().getName();
    }

    public String associationCode() {
        return attribute(ASSOCIATION_CODE);
    }

    public Staff staff() {
        return new Staff(name(), attribute(FULL_NAME));
    }

    public boolean is(Role role) {
        return authentication().getAuthorities().contains(role.authority());
    }

    private static String attribute(String name) {
        return Objects.requireNonNull(principal().getAttribute(name), name);
    }

    private static OAuth2AuthenticatedPrincipal principal() {
        return (OAuth2AuthenticatedPrincipal)
                Objects.requireNonNull(authentication().getPrincipal());
    }

    private static Authentication authentication() {
        return Objects.requireNonNull(SecurityContextHolder.getContext().getAuthentication());
    }
}
