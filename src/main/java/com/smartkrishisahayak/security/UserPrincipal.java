package com.smartkrishisahayak.security;

import com.smartkrishisahayak.entity.User;
import com.smartkrishisahayak.entity.enums.PreferredLanguage;
import com.smartkrishisahayak.entity.enums.UserRole;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

public class UserPrincipal implements UserDetails {

    private final Long id;
    private final UUID supabaseAuthUserId;
    private final String fullName;
    private final String mobileNumber;
    private final String email;
    private final PreferredLanguage preferredLanguage;
    private final UserRole role;
    private final boolean enabled;
    private final Collection<? extends GrantedAuthority> authorities;

    public UserPrincipal(Long id, UUID supabaseAuthUserId, String fullName, String mobileNumber, String email,
                         PreferredLanguage preferredLanguage, UserRole role, boolean enabled,
                         Collection<? extends GrantedAuthority> authorities) {
        this.id = id;
        this.supabaseAuthUserId = supabaseAuthUserId;
        this.fullName = fullName;
        this.mobileNumber = mobileNumber;
        this.email = email;
        this.preferredLanguage = preferredLanguage;
        this.role = role;
        this.enabled = enabled;
        this.authorities = authorities;
    }

    public static UserPrincipal create(User user) {
        List<GrantedAuthority> authorities = Collections.singletonList(
                new SimpleGrantedAuthority(user.getRole().name())
        );

        return new UserPrincipal(
                user.getId(),
                user.getSupabaseAuthUserId(),
                user.getFullName(),
                user.getMobileNumber(),
                user.getEmail(),
                user.getPreferredLanguage(),
                user.getRole(),
                user.isEnabled(),
                authorities
        );
    }

    public Long getId() {
        return id;
    }

    public UUID getSupabaseAuthUserId() {
        return supabaseAuthUserId;
    }

    public String getFullName() {
        return fullName;
    }

    public String getMobileNumber() {
        return mobileNumber;
    }

    public String getEmail() {
        return email;
    }

    public PreferredLanguage getPreferredLanguage() {
        return preferredLanguage;
    }

    public UserRole getRole() {
        return role;
    }

    @Override
    public String getUsername() {
        if (supabaseAuthUserId != null) {
            return supabaseAuthUserId.toString();
        }
        return email != null ? email : mobileNumber;
    }

    @Override
    public String getPassword() {
        return null;
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return authorities;
    }

    @Override
    public boolean isAccountNonExpired() {
        return true;
    }

    @Override
    public boolean isAccountNonLocked() {
        return true;
    }

    @Override
    public boolean isCredentialsNonExpired() {
        return true;
    }

    @Override
    public boolean isEnabled() {
        return enabled;
    }
}
