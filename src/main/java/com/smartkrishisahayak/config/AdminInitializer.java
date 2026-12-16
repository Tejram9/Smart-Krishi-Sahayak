package com.smartkrishisahayak.config;

import com.smartkrishisahayak.entity.User;
import com.smartkrishisahayak.entity.enums.PreferredLanguage;
import com.smartkrishisahayak.entity.enums.UserRole;
import com.smartkrishisahayak.repository.UserRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * Ensures at least one server-assigned administrator record exists in public.users
 * and links its Supabase Auth identity UUID when APP_ADMIN_SUPABASE_USER_ID is configured.
 * <p>
 * Security guarantee: Never writes or resets passwords/hashes in PostgreSQL;
 * authentication credentials remain managed exclusively by Supabase Auth.
 */
@Component
@Order(1)
public class AdminInitializer implements CommandLineRunner {

    private static final Logger logger = Logger.getLogger(AdminInitializer.class.getName());

    private final UserRepository userRepository;

    @Value("${app.admin.supabase-user-id:}")
    private String adminSupabaseUserId;

    @Value("${app.admin.mobile:9999999999}")
    private String adminMobile;

    @Value("${app.admin.email:admin@smartkrishi.gov.in}")
    private String adminEmail;

    @Autowired
    public AdminInitializer(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    @Override
    public void run(String... args) {
        String effectiveEmail = (adminEmail != null && !adminEmail.trim().isEmpty())
                ? adminEmail.trim().toLowerCase()
                : "admin@smartkrishi.gov.in";
        String effectiveMobile = (adminMobile != null && !adminMobile.trim().isEmpty())
                ? adminMobile.trim()
                : null;
        UUID configuredUuid = parseOptionalUuid(adminSupabaseUserId);

        if (configuredUuid != null) {
            Optional<User> existingByUuid = userRepository.findBySupabaseAuthUserId(configuredUuid);
            if (existingByUuid.isPresent()) {
                User admin = existingByUuid.get();
                boolean changed = false;
                if (admin.getRole() != UserRole.ROLE_ADMIN) {
                    admin.setRole(UserRole.ROLE_ADMIN);
                    changed = true;
                }
                if (admin.getEmail() == null || admin.getEmail().isBlank()) {
                    admin.setEmail(effectiveEmail);
                    changed = true;
                }
                if (changed) {
                    userRepository.save(admin);
                }
                logger.info("Verified Supabase Auth administrator mapping for UID=" + configuredUuid);
                return;
            }
        }

        List<User> admins = userRepository.findByRole(UserRole.ROLE_ADMIN);
        if (admins.isEmpty()) {
            Optional<User> existingByEmail = userRepository.findByEmailIgnoreCase(effectiveEmail);
            if (existingByEmail.isPresent()) {
                User admin = existingByEmail.get();
                admin.setRole(UserRole.ROLE_ADMIN);
                if (configuredUuid != null && admin.getSupabaseAuthUserId() == null) {
                    admin.setSupabaseAuthUserId(configuredUuid);
                }
                userRepository.save(admin);
                logger.info("Promoted configured administrator email record: " + effectiveEmail);
            } else {
                logger.info("No admin account found. Seeding initial server-managed administrator profile...");
                String safeMobile = (effectiveMobile != null && !userRepository.existsByMobileNumber(effectiveMobile))
                        ? effectiveMobile
                        : null;
                User admin = new User(
                        configuredUuid,
                        "System Admin",
                        effectiveEmail,
                        safeMobile,
                        PreferredLanguage.EN,
                        UserRole.ROLE_ADMIN
                );
                userRepository.save(admin);
                logger.info("Initial admin record created for email: " + effectiveEmail
                        + (configuredUuid != null ? " (linked to Supabase UID " + configuredUuid + ")" : " (awaiting Supabase Auth UID link)"));
            }
        } else if (configuredUuid != null) {
            for (User admin : admins) {
                if (admin.getSupabaseAuthUserId() == null
                        && (effectiveEmail.equalsIgnoreCase(admin.getEmail()) || admins.size() == 1)) {
                    admin.setSupabaseAuthUserId(configuredUuid);
                    if (admin.getEmail() == null || admin.getEmail().isBlank()) {
                        admin.setEmail(effectiveEmail);
                    }
                    userRepository.save(admin);
                    logger.info("Linked existing admin ID=" + admin.getId() + " to Supabase Auth UID=" + configuredUuid);
                    break;
                }
            }
        }
    }

    private static UUID parseOptionalUuid(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(raw.trim());
        } catch (IllegalArgumentException ex) {
            logger.warning("Ignoring invalid APP_ADMIN_SUPABASE_USER_ID UUID format.");
            return null;
        }
    }
}
