package com.smartkrishisahayak.security;

import com.smartkrishisahayak.config.SupabaseProperties;
import com.smartkrishisahayak.service.SupabaseUserSyncService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.annotation.web.configurers.HeadersConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.net.URI;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

    private final RateLimitingFilter rateLimitingFilter;
    private final CustomAuthenticationEntryPoint authenticationEntryPoint;
    private final CustomAccessDeniedHandler accessDeniedHandler;
    private final SupabaseProperties supabaseProperties;

    @Value("${app.cors.allowed-origins:https://smart-krishi-sahayak-86ks.vercel.app,https://*.vercel.app,http://localhost:8080,http://127.0.0.1:8080,http://localhost:3000,http://127.0.0.1:3000}")
    private String allowedOriginsConfig;

    @Autowired
    public SecurityConfig(
            RateLimitingFilter rateLimitingFilter,
            CustomAuthenticationEntryPoint authenticationEntryPoint,
            CustomAccessDeniedHandler accessDeniedHandler,
            SupabaseProperties supabaseProperties) {
        this.rateLimitingFilter = rateLimitingFilter;
        this.authenticationEntryPoint = authenticationEntryPoint;
        this.accessDeniedHandler = accessDeniedHandler;
        this.supabaseProperties = supabaseProperties;
    }

    @Bean
    @ConditionalOnMissingBean(JwtDecoder.class)
    public JwtDecoder supabaseJwtDecoder() {
        return new SupabaseJwtDecoder(supabaseProperties);
    }

    @Bean
    public SupabaseJwtAuthenticationConverter supabaseJwtAuthenticationConverter(SupabaseUserSyncService syncService) {
        return new SupabaseJwtAuthenticationConverter(syncService);
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration configuration = new CorsConfiguration();
        List<String> originPatterns = new java.util.ArrayList<>(Arrays.stream(allowedOriginsConfig.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .collect(Collectors.toList()));
        if (!originPatterns.contains("https://*.vercel.app")) {
            originPatterns.add("https://*.vercel.app");
        }
        configuration.setAllowedOriginPatterns(originPatterns);
        configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE", "OPTIONS", "PATCH"));
        configuration.setAllowedHeaders(List.of("*"));
        configuration.setExposedHeaders(List.of("Authorization", "Content-Type"));
        configuration.setAllowCredentials(true);
        configuration.setMaxAge(3600L);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }

    @Bean
    public SecurityFilterChain filterChain(
            HttpSecurity http,
            JwtDecoder jwtDecoder,
            SupabaseJwtAuthenticationConverter jwtAuthenticationConverter) throws Exception {
        String supabaseConnectOrigin = resolveSafeOrigin(supabaseProperties.resolveBaseUrl());
        String connectSrc = "'self' https://smart-krishi-sahayak-86ks.vercel.app https://*.vercel.app https://generativelanguage.googleapis.com https://api.open-meteo.com https://*.supabase.co wss://*.supabase.co"
                + (supabaseConnectOrigin.isEmpty() ? "" : " " + supabaseConnectOrigin);

        http
                .cors(Customizer.withDefaults())
                .csrf(AbstractHttpConfigurer::disable)
                .headers(headers -> headers
                        .frameOptions(HeadersConfigurer.FrameOptionsConfig::deny)
                        .contentTypeOptions(Customizer.withDefaults())
                        .httpStrictTransportSecurity(hsts -> hsts
                                .includeSubDomains(true)
                                .maxAgeInSeconds(31536000)
                        )
                        .contentSecurityPolicy(csp -> csp
                                .policyDirectives("default-src 'self'; " +
                                        "script-src 'self' 'unsafe-inline' https://cdn.jsdelivr.net; " +
                                        "style-src 'self' 'unsafe-inline' https://cdn.jsdelivr.net https://fonts.googleapis.com; " +
                                        "font-src 'self' https://cdn.jsdelivr.net https://fonts.gstatic.com data:; " +
                                        "img-src 'self' data: https: blob:; " +
                                        "connect-src " + connectSrc + "; " +
                                        "frame-ancestors 'none'; " +
                                        "object-src 'none'; " +
                                        "base-uri 'self';")
                        )
                        .referrerPolicy(referrer -> referrer.policy(
                                ReferrerPolicyHeaderWriter.ReferrerPolicy.STRICT_ORIGIN_WHEN_CROSS_ORIGIN))
                        .permissionsPolicy(permissions -> permissions.policy("camera=(), microphone=(), geolocation=(self)"))
                )
                .exceptionHandling(exception -> exception
                        .authenticationEntryPoint(authenticationEntryPoint)
                        .accessDeniedHandler(accessDeniedHandler)
                )
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        // Public Endpoints
                        .requestMatchers(HttpMethod.GET,
                                "/api/v1/auth/config",
                                "/api/v1/health",
                                "/api/v1/ai/health",
                                "/api/ai/health",
                                "/api/v1/advisory/weather",
                                "/api/v1/disease/status",
                                "/api/disease/status",
                                "/api/v1/disease/images/**",
                                "/api/disease/images/**").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/advisory/recommend-crops").permitAll()
                        // Legacy password endpoints remain reachable without bearer token only to return explicit 403/410 deprecation errors
                        .requestMatchers(HttpMethod.POST,
                                "/api/v1/auth/register",
                                "/api/v1/auth/register-admin",
                                "/api/v1/auth/login",
                                "/api/v1/auth/forgot-password",
                                "/api/v1/auth/verify-reset-token",
                                "/api/v1/auth/reset-password").permitAll()
                        .requestMatchers("/", "/*.html", "/css/**", "/js/**", "/lang/**", "/assets/**", "/images/**", "/favicon.ico").permitAll()

                        // Farmer & Admin Protected Endpoints
                        .requestMatchers("/api/v1/farmer/**").hasAuthority("ROLE_FARMER")
                        .requestMatchers("/api/v1/admin/**").hasAuthority("ROLE_ADMIN")

                        // All Other Endpoints require a verified Supabase Auth JWT
                        .anyRequest().authenticated()
                )
                .oauth2ResourceServer(oauth2 -> oauth2
                        .authenticationEntryPoint(authenticationEntryPoint)
                        .accessDeniedHandler(accessDeniedHandler)
                        .jwt(jwt -> jwt
                                .decoder(jwtDecoder)
                                .jwtAuthenticationConverter(jwtAuthenticationConverter)
                        )
                );

        http.addFilterBefore(rateLimitingFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }

    private static String resolveSafeOrigin(String url) {
        if (url == null || url.isBlank()) {
            return "";
        }
        try {
            URI uri = URI.create(url.trim());
            if (uri.getScheme() != null && uri.getHost() != null
                    && ("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme()))) {
                int port = uri.getPort();
                return uri.getScheme().toLowerCase() + "://" + uri.getHost().toLowerCase() + (port > 0 ? ":" + port : "");
            }
        } catch (Exception ignored) {
        }
        return "";
    }
}
