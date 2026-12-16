package com.smartkrishisahayak.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "app.supabase")
public class SupabaseProperties {

    private String url = "";
    private String publishableKey = "";
    private String jwksUri = "";
    private String issuer = "";
    private String audience = "authenticated";
    private String jwtSecret = "";
    private boolean phoneAuthEnabled = false;
    private boolean anonymousAuthEnabled = false;

    public String getUrl() {
        return url;
    }

    public void setUrl(String url) {
        this.url = url != null ? url.trim() : "";
    }

    public String getPublishableKey() {
        return publishableKey;
    }

    public void setPublishableKey(String publishableKey) {
        this.publishableKey = publishableKey != null ? publishableKey.trim() : "";
    }

    public String getJwksUri() {
        return jwksUri;
    }

    public void setJwksUri(String jwksUri) {
        this.jwksUri = jwksUri != null ? jwksUri.trim() : "";
    }

    public String getIssuer() {
        return issuer;
    }

    public void setIssuer(String issuer) {
        this.issuer = issuer != null ? issuer.trim() : "";
    }

    public String getAudience() {
        return audience;
    }

    public void setAudience(String audience) {
        this.audience = audience != null ? audience.trim() : "";
    }

    public String getJwtSecret() {
        return jwtSecret;
    }

    public void setJwtSecret(String jwtSecret) {
        this.jwtSecret = jwtSecret != null ? jwtSecret.trim() : "";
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

    public String resolveBaseUrl() {
        if (url == null || url.isBlank()) {
            return "";
        }
        return url.replaceAll("/+$", "");
    }

    public String resolveJwksUri() {
        if (jwksUri != null && !jwksUri.isBlank()) {
            return jwksUri;
        }
        String base = resolveBaseUrl();
        return base.isEmpty() ? "" : base + "/auth/v1/.well-known/jwks.json";
    }

    public String resolveIssuer() {
        if (issuer != null && !issuer.isBlank()) {
            return issuer;
        }
        String base = resolveBaseUrl();
        return base.isEmpty() ? "" : base + "/auth/v1";
    }

    public String resolveAudience() {
        return (audience != null && !audience.isBlank()) ? audience : "authenticated";
    }
}
