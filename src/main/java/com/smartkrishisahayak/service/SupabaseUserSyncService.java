package com.smartkrishisahayak.service;

import com.smartkrishisahayak.dto.request.SupabaseSyncRequest;
import com.smartkrishisahayak.dto.response.UserProfileResponse;
import com.smartkrishisahayak.security.UserPrincipal;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.oauth2.jwt.Jwt;

public interface SupabaseUserSyncService {

    /**
     * Resolves (or provisions with server-assigned ROLE_FARMER) the application User
     * associated with the verified Supabase JWT 'sub' UUID.
     */
    UserPrincipal resolveAuthenticatedPrincipal(Jwt jwt);

    /**
     * Synchronizes permitted profile fields for the authenticated Supabase user
     * using ONLY the verified JWT 'sub' claim and server-assigned role.
     */
    UserProfileResponse syncAccount(Jwt jwt, SupabaseSyncRequest request, HttpServletRequest httpRequest);
}
