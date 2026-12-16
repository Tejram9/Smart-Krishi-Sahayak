package com.smartkrishisahayak.dto.response;

/**
 * Public, non-secret Supabase Auth configuration exposed to the browser client.
 */
public class AuthConfigResponse {

    private String supabaseUrl;
    private String supabasePublishableKey;
    private String authProvider;
    private boolean phoneAuthEnabled;
    private boolean anonymousAuthEnabled;

    public AuthConfigResponse() {
    }

    public AuthConfigResponse(String supabaseUrl, String supabasePublishableKey, String authProvider,
                              boolean phoneAuthEnabled, boolean anonymousAuthEnabled) {
        this.supabaseUrl = supabaseUrl;
        this.supabasePublishableKey = supabasePublishableKey;
        this.authProvider = authProvider;
        this.phoneAuthEnabled = phoneAuthEnabled;
        this.anonymousAuthEnabled = anonymousAuthEnabled;
    }

    public String getSupabaseUrl() {
        return supabaseUrl;
    }

    public void setSupabaseUrl(String supabaseUrl) {
        this.supabaseUrl = supabaseUrl;
    }

    public String getSupabasePublishableKey() {
        return supabasePublishableKey;
    }

    public void setSupabasePublishableKey(String supabasePublishableKey) {
        this.supabasePublishableKey = supabasePublishableKey;
    }

    public String getAuthProvider() {
        return authProvider;
    }

    public void setAuthProvider(String authProvider) {
        this.authProvider = authProvider;
    }

    public boolean isPhoneAuthEnabled() {
        return phoneAuthEnabled;
    }

    public void setPhoneAuthEnabled(boolean phoneAuthEnabled) {
        this.phoneAuthEnabled = phoneAuthEnabled;
    }

    public boolean isAnonymousAuthEnabled() {
        return anonymousAuthEnabled;
    }

    public void setAnonymousAuthEnabled(boolean anonymousAuthEnabled) {
        this.anonymousAuthEnabled = anonymousAuthEnabled;
    }
}
