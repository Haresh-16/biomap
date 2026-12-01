package com.biomap.api.dev;

import com.biomap.api.config.AppProperties;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import org.springframework.context.annotation.Profile;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import java.util.Map;

/**
 * Local sign-in without Cognito: POST an email, get a token. Only registered under the "dev" profile,
 * so it does not exist in production builds that run with the default profile.
 */
@RestController
@Profile("dev")
public class DevAuthController {
    private final NimbusJwtEncoder encoder;

    public DevAuthController(AppProperties props) {
        var key = new SecretKeySpec(props.auth().devSecret().getBytes(StandardCharsets.UTF_8), "HmacSHA256");
        this.encoder = new NimbusJwtEncoder(new ImmutableSecret<>(key));
    }

    public record TokenRequest(@NotBlank @Email String email) {}

    @PostMapping("/api/dev/token")
    public Map<String, Object> token(@Valid @RequestBody TokenRequest req) {
        String email = req.email().toLowerCase(Locale.ROOT);
        Instant now = Instant.now();
        var claims = JwtClaimsSet.builder()
                .subject("dev|" + email)
                .claim("email", email)
                .claim("token_use", "access")
                .issuedAt(now)
                .expiresAt(now.plus(12, ChronoUnit.HOURS))
                .build();
        String token = encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();
        return Map.of("access_token", token, "token_type", "Bearer", "expires_in", 43200);
    }
}
