package com.smartkrishisahayak.security;

import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.smartkrishisahayak.entity.User;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.context.annotation.Profile;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Provides genuine RS256 cryptographic key pairs and a Spring Security OAuth2
 * {@link JwtDecoder} in the 'test' profile so integration tests exercise real
 * signature, issuer, audience, expiration, and subject UUID verification.
 */
@Configuration
@Profile("test")
public class SupabaseTestJwtSupport {

    public static final String TEST_ISSUER = "https://test-project.supabase.co/auth/v1";
    public static final String TEST_AUDIENCE = "authenticated";

    private static final KeyPair KEY_PAIR = generateRsaKeyPair();
    private static final KeyPair UNTRUSTED_KEY_PAIR = generateRsaKeyPair();

    private static KeyPair generateRsaKeyPair() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            return generator.generateKeyPair();
        } catch (Exception ex) {
            throw new IllegalStateException("Unable to initialize test RSA KeyPair", ex);
        }
    }

    @Bean
    @Primary
    @ConditionalOnMissingBean(name = "testSupabaseJwtDecoder")
    public JwtDecoder testSupabaseJwtDecoder() {
        NimbusJwtDecoder delegate = NimbusJwtDecoder
                .withPublicKey((RSAPublicKey) KEY_PAIR.getPublic())
                .build();
        return new SupabaseJwtDecoder(delegate, TEST_ISSUER, TEST_AUDIENCE);
    }

    public static String mintToken(User user) {
        UUID authId = user.getSupabaseAuthUserId() != null
                ? user.getSupabaseAuthUserId()
                : UUID.randomUUID();
        return mintToken(authId, user.getEmail(), true, Instant.now().plusSeconds(3600), TEST_ISSUER, TEST_AUDIENCE, null, KEY_PAIR);
    }

    public static String mintToken(UUID supabaseUserId, String email) {
        return mintToken(supabaseUserId, email, true, Instant.now().plusSeconds(3600), TEST_ISSUER, TEST_AUDIENCE, null, KEY_PAIR);
    }

    public static String mintToken(UUID supabaseUserId, String email, boolean emailVerified) {
        return mintToken(supabaseUserId, email, emailVerified, Instant.now().plusSeconds(3600), TEST_ISSUER, TEST_AUDIENCE, null, KEY_PAIR);
    }

    public static String mintTokenWithUserMetadata(UUID supabaseUserId, String email, Map<String, Object> userMetadata) {
        return mintToken(supabaseUserId, email, true, Instant.now().plusSeconds(3600), TEST_ISSUER, TEST_AUDIENCE, userMetadata, false, KEY_PAIR);
    }

    public static String mintAnonymousToken(UUID supabaseUserId) {
        return mintToken(supabaseUserId, "", false, Instant.now().plusSeconds(3600), TEST_ISSUER, TEST_AUDIENCE, Map.of("full_name", "Guest Farmer"), true, KEY_PAIR);
    }

    public static String mintExpiredToken(UUID supabaseUserId, String email) {
        return mintToken(supabaseUserId, email, true, Instant.now().minusSeconds(300), TEST_ISSUER, TEST_AUDIENCE, null, false, KEY_PAIR);
    }

    public static String mintWrongIssuerToken(UUID supabaseUserId, String email) {
        return mintToken(supabaseUserId, email, true, Instant.now().plusSeconds(3600), "https://evil-issuer.example.com/auth/v1", TEST_AUDIENCE, null, false, KEY_PAIR);
    }

    public static String mintWrongAudienceToken(UUID supabaseUserId, String email) {
        return mintToken(supabaseUserId, email, true, Instant.now().plusSeconds(3600), TEST_ISSUER, "wrong-audience", null, false, KEY_PAIR);
    }

    public static String mintUntrustedSignatureToken(UUID supabaseUserId, String email) {
        return mintToken(supabaseUserId, email, true, Instant.now().plusSeconds(3600), TEST_ISSUER, TEST_AUDIENCE, null, false, UNTRUSTED_KEY_PAIR);
    }

    public static String mintToken(
            UUID supabaseUserId,
            String email,
            boolean emailVerified,
            Instant expiresAt,
            String issuer,
            String audience,
            Map<String, Object> userMetadata,
            KeyPair signingKeyPair) {
        return mintToken(supabaseUserId, email, emailVerified, expiresAt, issuer, audience, userMetadata, false, signingKeyPair);
    }

    public static String mintToken(
            UUID supabaseUserId,
            String email,
            boolean emailVerified,
            Instant expiresAt,
            String issuer,
            String audience,
            Map<String, Object> userMetadata,
            boolean isAnonymous,
            KeyPair signingKeyPair) {
        try {
            JWTClaimsSet.Builder claims = new JWTClaimsSet.Builder()
                    .subject(supabaseUserId.toString())
                    .issuer(issuer)
                    .audience(List.of(audience))
                    .issueTime(Date.from(Instant.now().minusSeconds(5)))
                    .expirationTime(Date.from(expiresAt))
                    .claim("role", "authenticated")
                    .claim("is_anonymous", isAnonymous)
                    .claim("email_verified", emailVerified);

            if (email != null) {
                claims.claim("email", email);
            }
            if (userMetadata != null) {
                claims.claim("user_metadata", userMetadata);
            }

            JWSHeader header = new JWSHeader.Builder(JWSAlgorithm.RS256)
                    .type(JOSEObjectType.JWT)
                    .keyID("test-key-1")
                    .build();

            SignedJWT signedJWT = new SignedJWT(header, claims.build());
            signedJWT.sign(new RSASSASigner((RSAPrivateKey) signingKeyPair.getPrivate()));
            return signedJWT.serialize();
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to sign test Supabase JWT", ex);
        }
    }
}
