package lab.grants.stand;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.security.oauth2.core.OAuth2AuthenticatedPrincipal;
import org.springframework.security.oauth2.server.resource.introspection.BadOpaqueTokenException;
import org.springframework.security.oauth2.server.resource.introspection.OpaqueTokenIntrospector;

/** Tokens that live as long as the service runs. */
final class StandTokens implements OpaqueTokenIntrospector {
    private static final int BYTES = 32;
    private static final int MOST = 10_000;

    private final SecureRandom random = new SecureRandom();
    private final Map<String, OAuth2AuthenticatedPrincipal> signedIn = new LinkedHashMap<>() {
        private static final long serialVersionUID = 1;

        @Override
        protected boolean removeEldestEntry(Map.Entry<String, OAuth2AuthenticatedPrincipal> eldest) {
            return size() > MOST;
        }
    };

    synchronized String issue(OAuth2AuthenticatedPrincipal principal) {
        byte[] bytes = new byte[BYTES];
        random.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        signedIn.put(token, principal);
        return token;
    }

    @Override
    public synchronized OAuth2AuthenticatedPrincipal introspect(String token) {
        OAuth2AuthenticatedPrincipal principal = signedIn.get(token);
        if (principal == null) {
            throw new BadOpaqueTokenException("unknown token");
        }
        return principal;
    }
}
