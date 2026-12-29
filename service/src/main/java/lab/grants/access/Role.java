package lab.grants.access;

import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

public enum Role {
    /** Acts for one association. */
    APPLICANT,
    /** Reviews applications. */
    SPECIALIST,
    /** Confirms decisions. */
    HEAD;

    public GrantedAuthority authority() {
        return new SimpleGrantedAuthority("ROLE_" + name());
    }
}
