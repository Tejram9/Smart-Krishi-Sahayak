package com.smartkrishisahayak.service.impl;

import com.smartkrishisahayak.dto.request.SupabaseSyncRequest;
import com.smartkrishisahayak.dto.response.UserProfileResponse;
import com.smartkrishisahayak.entity.FarmerProfile;
import com.smartkrishisahayak.entity.User;
import com.smartkrishisahayak.entity.enums.PreferredLanguage;
import com.smartkrishisahayak.entity.enums.UserRole;
import com.smartkrishisahayak.exception.BadRequestException;
import com.smartkrishisahayak.repository.UserRepository;
import com.smartkrishisahayak.security.UserPrincipal;
import com.smartkrishisahayak.service.SupabaseUserSyncService;
import com.smartkrishisahayak.service.UserActivityService;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Service
public class SupabaseUserSyncServiceImpl implements SupabaseUserSyncService {

    private static final Logger log = LoggerFactory.getLogger(SupabaseUserSyncServiceImpl.class);

    private final UserRepository userRepository;
    private final UserActivityService userActivityService;

    @Value("${app.admin.supabase-user-id:}")
    private String configuredAdminSupabaseUserId;

    @Value("${app.admin.email:admin@smartkrishi.gov.in}")
    private String configuredAdminEmail;

    @Value("${app.supabase.anonymous-auth-enabled:false}")
    private boolean anonymousAuthEnabled;

    @Autowired
    public SupabaseUserSyncServiceImpl(UserRepository userRepository, UserActivityService userActivityService) {
        this.userRepository = userRepository;
        this.userActivityService = userActivityService;
    }

    @Override
    @Transactional
    public UserPrincipal resolveAuthenticatedPrincipal(Jwt jwt) {
        if (isAnonymousJwt(jwt) && !anonymousAuthEnabled) {
            throw new DisabledException("Anonymous guest authentication is disabled. Please log in with an email and password.");
        }
        User user = resolveOrProvisionUser(jwt);
        if (!user.isEnabled()) {
            throw new DisabledException("Your account has been disabled by an administrator.");
        }
        return UserPrincipal.create(user);
    }

    @Override
    @Transactional
    public UserProfileResponse syncAccount(Jwt jwt, SupabaseSyncRequest request, HttpServletRequest httpRequest) {
        boolean isAnonymous = isAnonymousJwt(jwt);
        if (isAnonymous && !anonymousAuthEnabled) {
            throw new DisabledException("Anonymous guest authentication is disabled. Please log in with an email and password.");
        }
        User user = resolveOrProvisionUser(jwt);
        if (!user.isEnabled()) {
            throw new DisabledException("Your account has been disabled by an administrator.");
        }

        if (request != null) {
            if (request.getFullName() != null && !request.getFullName().trim().isEmpty()) {
                user.setFullName(request.getFullName().trim());
            }

            if (request.getMobileNumber() != null) {
                String cleanMobile = request.getMobileNumber().trim();
                if (!cleanMobile.isEmpty()) {
                    Optional<User> mobileOwner = userRepository.findByMobileNumber(cleanMobile);
                    if (mobileOwner.isPresent() && !mobileOwner.get().getId().equals(user.getId())) {
                        throw new BadRequestException("Mobile number is already registered to another account.");
                    }
                    user.setMobileNumber(cleanMobile);
                }
            }

            if (request.getPreferredLanguage() != null) {
                user.setPreferredLanguage(request.getPreferredLanguage());
            }

            boolean hasFarmFields = hasAnyText(request.getState())
                    || hasAnyText(request.getDistrict())
                    || hasAnyText(request.getTaluka())
                    || hasAnyText(request.getVillage())
                    || request.getLandSizeAcres() != null
                    || hasAnyText(request.getPrimaryCrops())
                    || hasAnyText(request.getSoilType());

            if (hasFarmFields) {
                FarmerProfile profile = user.getFarmerProfile();
                if (profile == null) {
                    profile = new FarmerProfile();
                    profile.setUser(user);
                    profile.setState("Maharashtra");
                    profile.setDistrict("Pune");
                    user.setFarmerProfile(profile);
                }
                if (hasAnyText(request.getState())) {
                    profile.setState(request.getState().trim());
                }
                if (hasAnyText(request.getDistrict())) {
                    profile.setDistrict(request.getDistrict().trim());
                }
                if (request.getTaluka() != null) {
                    profile.setTaluka(request.getTaluka().trim().isEmpty() ? null : request.getTaluka().trim());
                }
                if (request.getVillage() != null) {
                    profile.setVillage(request.getVillage().trim().isEmpty() ? null : request.getVillage().trim());
                }
                if (request.getLandSizeAcres() != null) {
                    profile.setLandSizeAcres(request.getLandSizeAcres());
                }
                if (request.getPrimaryCrops() != null) {
                    profile.setPrimaryCrops(request.getPrimaryCrops().trim().isEmpty() ? null : request.getPrimaryCrops().trim());
                }
                if (request.getSoilType() != null) {
                    profile.setSoilType(request.getSoilType().trim().isEmpty() ? null : request.getSoilType().trim());
                }
            }

            user = userRepository.save(user);

            if (Boolean.TRUE.equals(request.getRecordLogin())) {
                try {
                    userActivityService.recordLogin(user, httpRequest);
                } catch (Exception ex) {
                    log.warn("Unable to record login activity for user ID={}: {}", user.getId(), ex.getMessage());
                }
            }
        }

        return mapToUserProfileResponse(user, isAnonymous);
    }

    private User resolveOrProvisionUser(Jwt jwt) {
        UUID supabaseUserId = parseSubjectUuid(jwt);
        boolean isAnonymous = isAnonymousJwt(jwt);
        String jwtEmail = isAnonymous ? null : normalizeEmail(jwt.getClaimAsString("email"));
        boolean topLevelEmailVerified = !isAnonymous && Boolean.TRUE.equals(jwt.getClaim("email_verified"));

        Optional<User> existingByUuid = userRepository.findBySupabaseAuthUserId(supabaseUserId);
        if (existingByUuid.isPresent()) {
            User existing = existingByUuid.get();
            if (jwtEmail != null && !jwtEmail.equalsIgnoreCase(existing.getEmail())) {
                Optional<User> emailOwner = userRepository.findByEmailIgnoreCase(jwtEmail);
                if (emailOwner.isEmpty() || emailOwner.get().getId().equals(existing.getId())) {
                    existing.setEmail(jwtEmail);
                    existing = userRepository.save(existing);
                }
            }
            if (isAnonymous && existing.getFarmerProfile() == null) {
                existing.setFarmerProfile(new FarmerProfile(existing, "Maharashtra", "Pune", null, null, null, null, null));
                existing = userRepository.save(existing);
            }
            return existing;
        }

        // Anonymous Supabase sessions must never link to pre-existing accounts; they always provision an isolated guest farmer.
        if (!isAnonymous) {
            // Check if this Supabase UUID is explicitly configured as the initial server-side admin identity
            UUID adminUuid = parseOptionalUuid(configuredAdminSupabaseUserId);
            if (adminUuid != null && adminUuid.equals(supabaseUserId)) {
                Optional<User> unlinkedAdmin = findUnlinkedAdminByConfiguredEmail();
                if (unlinkedAdmin.isPresent()) {
                    User admin = unlinkedAdmin.get();
                    admin.setSupabaseAuthUserId(supabaseUserId);
                    if (jwtEmail != null) {
                        admin.setEmail(jwtEmail);
                    }
                    return userRepository.save(admin);
                }
            }

            // Link pre-existing unlinked user ONLY when top-level JWT email_verified is explicitly true
            // (never from editable user_metadata, preventing account takeover via unverified email claims).
            if (jwtEmail != null && topLevelEmailVerified) {
                Optional<User> byEmail = userRepository.findByEmailIgnoreCase(jwtEmail);
                if (byEmail.isPresent() && byEmail.get().getSupabaseAuthUserId() == null) {
                    User linked = byEmail.get();
                    linked.setSupabaseAuthUserId(supabaseUserId);
                    return userRepository.save(linked);
                }
            }
        }

        // Provision brand-new application user with server-enforced ROLE_FARMER (unless explicit admin UUID)
        UUID adminUuid = !isAnonymous ? parseOptionalUuid(configuredAdminSupabaseUserId) : null;
        UserRole assignedRole = (adminUuid != null && adminUuid.equals(supabaseUserId))
                ? UserRole.ROLE_ADMIN
                : UserRole.ROLE_FARMER;

        String defaultName = deriveFullName(jwt, jwtEmail, isAnonymous);
        String uniqueSafeEmail = resolveNonConflictingEmail(jwtEmail);
        PreferredLanguage defaultLang = deriveLanguage(jwt);

        User newUser = new User(
                supabaseUserId,
                defaultName,
                uniqueSafeEmail,
                null,
                defaultLang,
                assignedRole
        );

        if (isAnonymous) {
            newUser.setFarmerProfile(new FarmerProfile(newUser, "Maharashtra", "Pune", null, null, null, null, null));
        }

        try {
            User saved = userRepository.save(newUser);
            log.info("Provisioned local user ID={} for Supabase Auth sub={} (anonymous={}) with role={}",
                    saved.getId(), supabaseUserId, isAnonymous, assignedRole);
            return saved;
        } catch (DataIntegrityViolationException ex) {
            return userRepository.findBySupabaseAuthUserId(supabaseUserId)
                    .orElseThrow(() -> ex);
        }
    }

    private Optional<User> findUnlinkedAdminByConfiguredEmail() {
        if (configuredAdminEmail != null && !configuredAdminEmail.isBlank()) {
            Optional<User> byEmail = userRepository.findByEmailIgnoreCase(configuredAdminEmail.trim());
            if (byEmail.isPresent() && byEmail.get().getSupabaseAuthUserId() == null
                    && byEmail.get().getRole() == UserRole.ROLE_ADMIN) {
                return byEmail;
            }
        }
        return userRepository.findByRole(UserRole.ROLE_ADMIN).stream()
                .filter(u -> u.getSupabaseAuthUserId() == null)
                .findFirst();
    }

    private String resolveNonConflictingEmail(String jwtEmail) {
        if (jwtEmail == null) {
            return null;
        }
        return userRepository.findByEmailIgnoreCase(jwtEmail).isPresent() ? null : jwtEmail;
    }

    private static UUID parseSubjectUuid(Jwt jwt) {
        String sub = jwt != null ? jwt.getSubject() : null;
        if (sub == null || sub.isBlank()) {
            throw new BadRequestException("Authenticated token is missing a valid user identifier.");
        }
        try {
            return UUID.fromString(sub.trim());
        } catch (IllegalArgumentException ex) {
            throw new BadRequestException("Authenticated token user identifier is not a valid UUID.");
        }
    }

    private static UUID parseOptionalUuid(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(raw.trim());
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private static String normalizeEmail(String raw) {
        if (raw == null) return null;
        String clean = raw.trim().toLowerCase();
        return clean.isEmpty() ? null : clean;
    }

    private static boolean isAnonymousJwt(Jwt jwt) {
        return jwt != null && Boolean.TRUE.equals(jwt.getClaim("is_anonymous"));
    }

    private static String deriveFullName(Jwt jwt, String email, boolean isAnonymous) {
        Object metaObj = jwt.getClaim("user_metadata");
        if (metaObj instanceof Map<?, ?> meta) {
            Object fn = meta.get("full_name");
            if (fn instanceof String s && !s.trim().isEmpty()) {
                String clean = s.trim();
                return clean.length() > 100 ? clean.substring(0, 100) : clean;
            }
            Object name = meta.get("name");
            if (name instanceof String s && !s.trim().isEmpty()) {
                String clean = s.trim();
                return clean.length() > 100 ? clean.substring(0, 100) : clean;
            }
        }
        if (email != null && email.contains("@")) {
            String localPart = email.substring(0, email.indexOf('@'));
            if (!localPart.isBlank()) {
                return localPart.length() > 100 ? localPart.substring(0, 100) : localPart;
            }
        }
        return isAnonymous ? "Guest Farmer" : "Farmer User";
    }

    private static PreferredLanguage deriveLanguage(Jwt jwt) {
        Object metaObj = jwt.getClaim("user_metadata");
        if (metaObj instanceof Map<?, ?> meta) {
            Object langObj = meta.get("preferred_language");
            if (langObj instanceof String s && !s.isBlank()) {
                try {
                    return PreferredLanguage.valueOf(s.trim().toUpperCase());
                } catch (IllegalArgumentException ignored) {
                }
            }
        }
        return PreferredLanguage.MR;
    }

    private static boolean hasAnyText(String s) {
        return s != null && !s.trim().isEmpty();
    }

    private UserProfileResponse mapToUserProfileResponse(User user, boolean isAnonymous) {
        UserProfileResponse response = new UserProfileResponse();
        response.setUserId(user.getId());
        response.setSupabaseAuthUserId(user.getSupabaseAuthUserId());
        response.setFullName(user.getFullName());
        response.setMobileNumber(user.getMobileNumber());
        response.setEmail(user.getEmail());
        response.setPreferredLanguage(user.getPreferredLanguage());
        response.setRole(user.getRole());
        response.setEnabled(user.isEnabled());
        response.setGuest(isAnonymous);
        response.setCreatedAt(user.getCreatedAt());

        if (user.getFarmerProfile() != null) {
            FarmerProfile profile = user.getFarmerProfile();
            response.setState(profile.getState());
            response.setDistrict(profile.getDistrict());
            response.setTaluka(profile.getTaluka());
            response.setVillage(profile.getVillage());
            response.setLandSizeAcres(profile.getLandSizeAcres());
            response.setPrimaryCrops(profile.getPrimaryCrops());
            response.setSoilType(profile.getSoilType());
        }

        return response;
    }
}
