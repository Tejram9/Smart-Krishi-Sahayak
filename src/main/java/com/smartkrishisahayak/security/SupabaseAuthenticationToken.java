package com.smartkrishisahayak.security;

import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

import java.util.Collection;

/**
 * Authenticated Spring Security token backed by a verified Supabase Auth {@link Jwt}
 * and its synchronized {@link UserPrincipal}.
 */
public class SupabaseAuthenticationToken extends AbstractAuthenticationToken {

    private final UserPrincipal principal;
    private final Jwt jwt;

    public SupabaseAuthenticationToken(
            UserPrincipal principal,
            Jwt jwt,
            Collection<? extends GrantedAuthority> authorities) {
        super(authorities);
        this.principal = principal;
        this.jwt = jwt;
        setAuthenticated(true);
    }

    @Override
    public Object getCredentials() {
        return jwt;
    }

    @Override
    public Object getPrincipal() {
        return principal;
    }

    public Jwt getJwt() {
        return jwt;
    }

    @Override
    public void eraseCredentials() {
        // Keep verified Jwt reference available for /api/v1/auth/sync claim extraction
    }
}
