package com.smartkrishisahayak.security;

import com.nimbusds.jose.Algorithm;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jwt.SignedJWT;
import com.smartkrishisahayak.config.SupabaseProperties;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.*;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.text.ParseException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Cryptographically verifies Supabase Auth access tokens.
 * <p>
 * Supports:
 * - Asymmetric JWKS verification (ES256 / RS256) against {SUPABASE_URL}/auth/v1/.well-known/jwks.json
 * - Optional Legacy HS256 verification strictly when SUPABASE_JWT_SECRET is explicitly configured
 * <p>
 * Enforces exp/nbf, issuer, audience, and UUID subject claim validation.
 * Never trusts an unverified or plain (alg=none) JWT.
 */
public class SupabaseJwtDecoder implements JwtDecoder {

    private final JwtDecoder jwksDecoder;
    private final JwtDecoder hmacDecoder;
    private final JwtDecoder overrideDelegate;
    private final OAuth2TokenValidator<Jwt> validator;

    public SupabaseJwtDecoder(SupabaseProperties properties) {
        String jwksUri = properties.resolveJwksUri();
        String expectedIssuer = properties.resolveIssuer();
        String expectedAudience = properties.resolveAudience();
        String jwtSecret = properties.getJwtSecret();

        this.validator = buildValidator(expectedIssuer, expectedAudience);

        if (jwksUri != null && !jwksUri.isBlank()) {
            NimbusJwtDecoder remoteJwksDecoder = NimbusJwtDecoder.withJwkSetUri(jwksUri)
                    .jwsAlgorithms(algs -> {
                        algs.add(SignatureAlgorithm.ES256);
                        algs.add(SignatureAlgorithm.RS256);
                    })
                    .build();
            remoteJwksDecoder.setJwtValidator(this.validator);
            this.jwksDecoder = remoteJwksDecoder;
        } else {
            this.jwksDecoder = null;
        }

        if (jwtSecret != null && !jwtSecret.isBlank()) {
            byte[] keyBytes = jwtSecret.getBytes(StandardCharsets.UTF_8);
            if (keyBytes.length < 32) {
                throw new IllegalStateException("SUPABASE_JWT_SECRET must be at least 32 bytes (256 bits) long.");
            }
            SecretKey secretKey = new SecretKeySpec(keyBytes, "HmacSHA256");
            NimbusJwtDecoder secretDecoder = NimbusJwtDecoder.withSecretKey(secretKey)
                    .macAlgorithm(MacAlgorithm.HS256)
                    .build();
            secretDecoder.setJwtValidator(this.validator);
            this.hmacDecoder = secretDecoder;
        } else {
            this.hmacDecoder = null;
        }

        this.overrideDelegate = null;
    }

    public SupabaseJwtDecoder(JwtDecoder overrideDelegate, String expectedIssuer, String expectedAudience) {
        this.jwksDecoder = null;
        this.hmacDecoder = null;
        this.overrideDelegate = overrideDelegate;
        this.validator = buildValidator(expectedIssuer, expectedAudience);
    }

    @Override
    public Jwt decode(String token) throws JwtException {
        if (token == null || token.isBlank()) {
            throw new BadJwtException("Missing bearer token.");
        }

        if (overrideDelegate != null) {
            Jwt jwt = overrideDelegate.decode(token);
            OAuth2TokenValidatorResult result = validator.validate(jwt);
            if (result.hasErrors()) {
                OAuth2Error err = result.getErrors().iterator().next();
                throw new JwtValidationException(err.getDescription(), result.getErrors());
            }
            return jwt;
        }

        Algorithm alg;
        try {
            SignedJWT signedJwt = SignedJWT.parse(token);
            alg = signedJwt.getHeader().getAlgorithm();
        } catch (ParseException ex) {
            throw new BadJwtException("Malformed JWT access token.", ex);
        }

        if (alg == null || Algorithm.NONE.equals(alg)) {
            throw new BadJwtException("Unsigned JWT tokens are rejected.");
        }

        if (JWSAlgorithm.ES256.equals(alg) || JWSAlgorithm.RS256.equals(alg)) {
            if (jwksDecoder == null) {
                throw new BadJwtException("Supabase JWKS verification is not configured (missing SUPABASE_URL / SUPABASE_JWKS_URI).");
            }
            return jwksDecoder.decode(token);
        }

        if (JWSAlgorithm.HS256.equals(alg)) {
            if (hmacDecoder == null) {
                throw new BadJwtException("HS256 Supabase token rejected: SUPABASE_JWT_SECRET is not configured, and asymmetric JWKS signing keys are preferred.");
            }
            return hmacDecoder.decode(token);
        }

        throw new BadJwtException("Unsupported JWT signing algorithm: " + alg.getName());
    }

    private static OAuth2TokenValidator<Jwt> buildValidator(String expectedIssuer, String expectedAudience) {
        List<OAuth2TokenValidator<Jwt>> validators = new ArrayList<>();
        validators.add(new JwtTimestampValidator(Duration.ofSeconds(30)));

        if (expectedIssuer != null && !expectedIssuer.isBlank()) {
            validators.add(new JwtIssuerValidator(expectedIssuer));
        }

        if (expectedAudience != null && !expectedAudience.isBlank()) {
            validators.add(jwt -> {
                List<String> audiences = jwt.getAudience();
                if (audiences != null && audiences.contains(expectedAudience)) {
                    return OAuth2TokenValidatorResult.success();
                }
                return OAuth2TokenValidatorResult.failure(
                        new OAuth2Error("invalid_token", "Invalid JWT audience claim.", null)
                );
            });
        }

        validators.add(jwt -> {
            String sub = jwt.getSubject();
            if (sub == null || sub.isBlank()) {
                return OAuth2TokenValidatorResult.failure(
                        new OAuth2Error("invalid_token", "JWT subject (sub) claim is required.", null)
                );
            }
            try {
                UUID.fromString(sub.trim());
                return OAuth2TokenValidatorResult.success();
            } catch (IllegalArgumentException ex) {
                return OAuth2TokenValidatorResult.failure(
                        new OAuth2Error("invalid_token", "JWT subject (sub) claim must be a valid Supabase user UUID.", null)
                );
            }
        });

        return new DelegatingOAuth2TokenValidator<>(validators);
    }
}
