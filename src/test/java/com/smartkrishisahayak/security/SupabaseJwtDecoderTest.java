package com.smartkrishisahayak.security;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.PlainJWT;
import com.nimbusds.jwt.SignedJWT;
import com.smartkrishisahayak.config.SupabaseProperties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtException;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SupabaseJwtDecoderTest {

    private static final String TEST_URL = "https://demo-proj.supabase.co";
    private static final String TEST_ISSUER = TEST_URL + "/auth/v1";
    private static final String TEST_HS256_SECRET = "0123456789abcdef0123456789abcdef0123456789abcdef";

    @Test
    @DisplayName("Rejects unsigned (alg=none) and malformed JWTs cleanly")
    void rejectsPlainAndMalformedTokens() {
        SupabaseProperties props = new SupabaseProperties();
        props.setUrl(TEST_URL);
        SupabaseJwtDecoder decoder = new SupabaseJwtDecoder(props);

        PlainJWT plain = new PlainJWT(new JWTClaimsSet.Builder()
                .subject(UUID.randomUUID().toString())
                .issuer(TEST_ISSUER)
                .audience(List.of("authenticated"))
                .expirationTime(Date.from(Instant.now().plusSeconds(3600)))
                .build());

        assertThatThrownBy(() -> decoder.decode(plain.serialize()))
                .isInstanceOf(BadJwtException.class);
        assertThatThrownBy(() -> decoder.decode("not.a.jwt"))
                .isInstanceOf(BadJwtException.class);
        assertThatThrownBy(() -> decoder.decode(""))
                .isInstanceOf(BadJwtException.class);
    }

    @Test
    @DisplayName("Rejects HS256 token when SUPABASE_JWT_SECRET is not configured")
    void rejectsHs256WithoutSecret() throws Exception {
        SupabaseProperties props = new SupabaseProperties();
        props.setUrl(TEST_URL);
        SupabaseJwtDecoder decoder = new SupabaseJwtDecoder(props);

        String hs256Token = signHs256(UUID.randomUUID().toString(), TEST_ISSUER, "authenticated", Instant.now().plusSeconds(3600));
        assertThatThrownBy(() -> decoder.decode(hs256Token))
                .isInstanceOf(BadJwtException.class)
                .hasMessageContaining("SUPABASE_JWT_SECRET is not configured");
    }

    @Test
    @DisplayName("Verifies valid HS256 token when SUPABASE_JWT_SECRET is configured and rejects invalid claims")
    void verifiesHs256AndValidatesClaims() throws Exception {
        SupabaseProperties props = new SupabaseProperties();
        props.setUrl(TEST_URL);
        props.setJwtSecret(TEST_HS256_SECRET);
        SupabaseJwtDecoder decoder = new SupabaseJwtDecoder(props);

        String sub = UUID.randomUUID().toString();
        String validToken = signHs256(sub, TEST_ISSUER, "authenticated", Instant.now().plusSeconds(3600));
        Jwt decoded = decoder.decode(validToken);
        assertThat(decoded.getSubject()).isEqualTo(sub);
        assertThat(decoded.getIssuer().toString()).isEqualTo(TEST_ISSUER);

        String expiredToken = signHs256(sub, TEST_ISSUER, "authenticated", Instant.now().minusSeconds(120));
        assertThatThrownBy(() -> decoder.decode(expiredToken)).isInstanceOf(JwtException.class);

        String wrongIssuer = signHs256(sub, "https://other.supabase.co/auth/v1", "authenticated", Instant.now().plusSeconds(3600));
        assertThatThrownBy(() -> decoder.decode(wrongIssuer)).isInstanceOf(JwtException.class);

        String wrongAudience = signHs256(sub, TEST_ISSUER, "anon", Instant.now().plusSeconds(3600));
        assertThatThrownBy(() -> decoder.decode(wrongAudience)).isInstanceOf(JwtException.class);

        String nonUuidSub = signHs256("not-a-uuid", TEST_ISSUER, "authenticated", Instant.now().plusSeconds(3600));
        assertThatThrownBy(() -> decoder.decode(nonUuidSub)).isInstanceOf(JwtException.class);
    }

    private static String signHs256(String sub, String iss, String aud, Instant exp) throws Exception {
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .subject(sub)
                .issuer(iss)
                .audience(List.of(aud))
                .expirationTime(Date.from(exp))
                .build();
        SignedJWT jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims);
        jwt.sign(new MACSigner(TEST_HS256_SECRET.getBytes(StandardCharsets.UTF_8)));
        return jwt.serialize();
    }
}
