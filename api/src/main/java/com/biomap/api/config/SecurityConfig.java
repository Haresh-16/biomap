package com.biomap.api.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Authentication: stateless bearer JWTs.
 *  - cognito mode: Cognito access tokens, verified against the pool's JWKS, client_id and token_use checked.
 *  - dev mode: HS256 tokens minted by DevAuthController (only exists under the "dev" profile).
 * Authorization: per-project roles enforced in ProjectAccessService; plan limits in EntitlementService.
 */
@Configuration
public class SecurityConfig {

    @Bean
    SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
            .csrf(c -> c.disable()) // bearer tokens only, no cookies
            .cors(c -> {})
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(a -> a
                .requestMatchers("/actuator/health/**", "/actuator/info").permitAll()
                .requestMatchers(HttpMethod.POST, "/api/billing/webhook/**").permitAll() // signature-verified
                .requestMatchers("/api/internal/**").permitAll()                         // shared-token verified
                .requestMatchers("/api/dev/**").permitAll()                              // dev profile only
                .requestMatchers(HttpMethod.GET, "/api/plans").permitAll()
                .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                .anyRequest().authenticated())
            .oauth2ResourceServer(o -> o.jwt(j -> {}));
        return http.build();
    }

    @Bean
    JwtDecoder jwtDecoder(AppProperties props, Environment env) {
        var auth = props.auth();
        if (auth.isDev()) {
            // Guard: self-signed tokens must never be accepted outside local development.
            if (!env.acceptsProfiles(Profiles.of("dev", "test"))) {
                throw new IllegalStateException("AUTH_MODE=dev is only allowed with the dev profile");
            }
            var key = new SecretKeySpec(auth.devSecret().getBytes(StandardCharsets.UTF_8), "HmacSHA256");
            return NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build();
        }
        if (auth.issuerUri() == null || auth.issuerUri().isBlank()) {
            throw new IllegalStateException("COGNITO_ISSUER_URI must be set when AUTH_MODE=cognito");
        }
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withIssuerLocation(auth.issuerUri()).build();
        OAuth2TokenValidator<Jwt> validator = new DelegatingOAuth2TokenValidator<>(
                JwtValidators.createDefaultWithIssuer(auth.issuerUri()),
                cognitoAccessToken(auth.clientId()));
        decoder.setJwtValidator(validator);
        return decoder;
    }

    /** Cognito access tokens carry client_id (not aud) and token_use=access. Reject ID tokens and other clients. */
    static OAuth2TokenValidator<Jwt> cognitoAccessToken(String clientId) {
        return jwt -> {
            boolean ok = "access".equals(jwt.getClaimAsString("token_use"))
                    && (clientId == null || clientId.isBlank() || clientId.equals(jwt.getClaimAsString("client_id")));
            return ok ? OAuth2TokenValidatorResult.success()
                      : OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token", "Not an access token for this client", null));
        };
    }

    @Bean
    CorsConfigurationSource corsConfigurationSource(AppProperties props) {
        var cfg = new CorsConfiguration();
        cfg.setAllowedOrigins(props.corsOrigins());
        cfg.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        cfg.setAllowedHeaders(List.of("Authorization", "Content-Type"));
        cfg.setMaxAge(3600L);
        var src = new UrlBasedCorsConfigurationSource();
        src.registerCorsConfiguration("/api/**", cfg);
        return src;
    }
}
