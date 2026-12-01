package com.biomap.api.user;

import com.biomap.api.common.ApiException;
import com.biomap.api.config.AppProperties;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.util.Map;

/**
 * Maps the authenticated JWT to a local user row, creating it on first sight.
 * Cognito access tokens do not carry the email, so on first login we ask Cognito's userInfo endpoint.
 */
@Service
public class CurrentUserService {
    private final AppUserRepository users;
    private final AppProperties props;
    private final RestClient http = RestClient.create();

    public CurrentUserService(AppUserRepository users, AppProperties props) {
        this.users = users;
        this.props = props;
    }

    /** Call from controllers, outside service transactions, so a first-login insert race can't poison them. */
    public AppUser require() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (!(auth instanceof JwtAuthenticationToken jwtAuth)) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "unauthorized", "Not signed in");
        }
        var jwt = jwtAuth.getToken();
        String sub = jwt.getSubject();
        return users.findBySubject(sub).orElseGet(() -> {
            String email = jwt.getClaimAsString("email");
            if (email == null || email.isBlank()) email = fetchEmail(jwt.getTokenValue());
            try {
                return users.saveAndFlush(new AppUser(sub, email));
            } catch (DataIntegrityViolationException race) {
                // concurrent first requests from the same user
                return users.findBySubject(sub).orElseThrow(() -> race);
            }
        });
    }

    private String fetchEmail(String accessToken) {
        String uri = props.auth().userinfoUri();
        if (uri == null || uri.isBlank()) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "unauthorized", "Token has no email and COGNITO_USERINFO_URI is not set");
        }
        @SuppressWarnings("unchecked")
        Map<String, Object> info = http.get().uri(uri)
                .header("Authorization", "Bearer " + accessToken)
                .retrieve().body(Map.class);
        Object email = info == null ? null : info.get("email");
        if (email == null) throw new ApiException(HttpStatus.UNAUTHORIZED, "unauthorized", "Email scope missing from token");
        return email.toString();
    }
}
