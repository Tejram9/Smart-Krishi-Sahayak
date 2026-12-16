package com.smartkrishisahayak.security;

import com.smartkrishisahayak.service.SupabaseUserSyncService;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * Converts a cryptographically verified Supabase Auth {@link Jwt} into a Spring Security
 * authentication token whose principal is {@link UserPrincipal} (backed by public.users
 * and its server-assigned database roles).
 */
public class SupabaseJwtAuthenticationConverter implements Converter<Jwt, AbstractAuthenticationToken> {

    private final SupabaseUserSyncService supabaseUserSyncService;

    public SupabaseJwtAuthenticationConverter(SupabaseUserSyncService supabaseUserSyncService) {
        this.supabaseUserSyncService = supabaseUserSyncService;
    }

    @Override
    public AbstractAuthenticationToken convert(Jwt jwt) {
        UserPrincipal principal = supabaseUserSyncService.resolveAuthenticatedPrincipal(jwt);
        return new SupabaseAuthenticationToken(principal, jwt, principal.getAuthorities());
    }
}
