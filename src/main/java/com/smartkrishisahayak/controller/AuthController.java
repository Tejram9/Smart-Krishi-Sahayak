package com.smartkrishisahayak.controller;

import com.smartkrishisahayak.config.SupabaseProperties;
import com.smartkrishisahayak.dto.request.SupabaseSyncRequest;
import com.smartkrishisahayak.dto.response.ApiResponse;
import com.smartkrishisahayak.dto.response.AuthConfigResponse;
import com.smartkrishisahayak.dto.response.UserProfileResponse;
import com.smartkrishisahayak.security.SupabaseAuthenticationToken;
import com.smartkrishisahayak.security.UserPrincipal;
import com.smartkrishisahayak.service.AuthService;
import com.smartkrishisahayak.service.SupabaseUserSyncService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final AuthService authService;
    private final SupabaseUserSyncService supabaseUserSyncService;
    private final SupabaseProperties supabaseProperties;

    @Autowired
    public AuthController(
            AuthService authService,
            SupabaseUserSyncService supabaseUserSyncService,
            SupabaseProperties supabaseProperties) {
        this.authService = authService;
        this.supabaseUserSyncService = supabaseUserSyncService;
        this.supabaseProperties = supabaseProperties;
    }

    /**
     * Public non-secret Supabase client configuration for frontend initialization.
     */
    @GetMapping("/config")
    public ResponseEntity<ApiResponse<AuthConfigResponse>> getAuthConfig() {
        AuthConfigResponse config = new AuthConfigResponse(
                supabaseProperties.resolveBaseUrl(),
                supabaseProperties.getPublishableKey(),
                "supabase",
                supabaseProperties.isPhoneAuthEnabled(),
                supabaseProperties.isAnonymousAuthEnabled()
        );
        return ResponseEntity.ok(ApiResponse.success("Auth configuration retrieved.", config));
    }

    /**
     * Securely synchronizes an authenticated Supabase user with public.users & farmer_profiles.
     * Accepts only a verified Supabase JWT; user UUID is taken strictly from the verified 'sub' claim.
     */
    @PostMapping("/sync")
    public ResponseEntity<ApiResponse<UserProfileResponse>> syncAuthenticatedUser(
            @Valid @RequestBody(required = false) SupabaseSyncRequest request,
            Authentication authentication,
            HttpServletRequest httpRequest) {
        if (!(authentication instanceof SupabaseAuthenticationToken authToken) || authToken.getJwt() == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error("A verified Supabase Auth JWT is required."));
        }
        UserProfileResponse profile = supabaseUserSyncService.syncAccount(authToken.getJwt(), request, httpRequest);
        return ResponseEntity.ok(ApiResponse.success("Account synchronized successfully.", profile));
    }

    @GetMapping("/me")
    public ResponseEntity<ApiResponse<UserProfileResponse>> getCurrentUser(
            @AuthenticationPrincipal UserPrincipal userPrincipal,
            Authentication authentication) {
        UserProfileResponse userProfileResponse = authService.getCurrentUserProfile(userPrincipal);
        if (authentication instanceof SupabaseAuthenticationToken authToken && authToken.getJwt() != null) {
            userProfileResponse.setGuest(Boolean.TRUE.equals(authToken.getJwt().getClaim("is_anonymous")));
        }
        return ResponseEntity.ok(ApiResponse.success("User profile fetched successfully.", userProfileResponse));
    }

    @PostMapping("/logout")
    public ResponseEntity<ApiResponse<String>> logout(@AuthenticationPrincipal UserPrincipal userPrincipal) {
        authService.logout(userPrincipal);
        return ResponseEntity.ok(ApiResponse.success("Logout successful. Session closed.", "LOGGED_OUT"));
    }

    @PostMapping("/register")
    public ResponseEntity<ApiResponse<Void>> legacyRegisterDisabled() {
        return ResponseEntity.status(HttpStatus.GONE)
                .body(ApiResponse.error("Registration is managed by Supabase Auth. Please sign up via the web client and call /api/v1/auth/sync."));
    }

    @PostMapping("/register-admin")
    public ResponseEntity<ApiResponse<Void>> registerAdminDisabled() {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(ApiResponse.error("Self-service administrator registration is disabled. Administrator roles are assigned only through secure server-side administration."));
    }

    @PostMapping("/login")
    public ResponseEntity<ApiResponse<Void>> legacyLoginDisabled() {
        return ResponseEntity.status(HttpStatus.GONE)
                .body(ApiResponse.error("Password login is managed by Supabase Auth. Please sign in via Supabase Auth and send the Bearer access token."));
    }

    @PostMapping({"/forgot-password", "/verify-reset-token", "/reset-password"})
    public ResponseEntity<ApiResponse<Void>> legacyPasswordResetDisabled() {
        return ResponseEntity.status(HttpStatus.GONE)
                .body(ApiResponse.error("Password recovery is managed by Supabase Auth."));
    }
}
