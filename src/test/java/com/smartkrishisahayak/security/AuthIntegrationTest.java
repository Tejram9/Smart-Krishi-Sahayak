package com.smartkrishisahayak.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartkrishisahayak.dto.request.SupabaseSyncRequest;
import com.smartkrishisahayak.entity.User;
import com.smartkrishisahayak.entity.enums.PreferredLanguage;
import com.smartkrishisahayak.entity.enums.UserRole;
import com.smartkrishisahayak.repository.UserLoginActivityRepository;
import com.smartkrishisahayak.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AuthIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private UserLoginActivityRepository userLoginActivityRepository;

    @Autowired
    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        userLoginActivityRepository.deleteAll();
        userRepository.findAll().stream()
                .filter(u -> u.getRole() != UserRole.ROLE_ADMIN)
                .forEach(userRepository::delete);
    }

    @Test
    @DisplayName("1. Public /api/v1/auth/config exposes non-secret Supabase Auth settings")
    void testPublicAuthConfig() throws Exception {
        mockMvc.perform(get("/api/v1/auth/config"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.supabaseUrl").value("https://test-project.supabase.co"))
                .andExpect(jsonPath("$.data.supabasePublishableKey").value("sb_publishable_test_key"))
                .andExpect(jsonPath("$.data.authProvider").value("supabase"));
    }

    @Test
    @DisplayName("2. Verified Supabase JWT provisions farmer via /api/v1/auth/sync and ignores spoofed role metadata")
    void testSupabaseSyncProvisionsFarmerAndIgnoresSpoofedRole() throws Exception {
        UUID supabaseUid = UUID.randomUUID();
        String token = SupabaseTestJwtSupport.mintTokenWithUserMetadata(
                supabaseUid,
                "ramesh@example.com",
                Map.of("role", "ROLE_ADMIN", "full_name", "Ramesh Patil")
        );

        SupabaseSyncRequest syncReq = new SupabaseSyncRequest();
        syncReq.setFullName("Ramesh Patil");
        syncReq.setMobileNumber("9876543210");
        syncReq.setPreferredLanguage(PreferredLanguage.MR);
        syncReq.setState("Maharashtra");
        syncReq.setDistrict("Nashik");
        syncReq.setLandSizeAcres(new BigDecimal("4.50"));
        syncReq.setRecordLogin(true);

        mockMvc.perform(post("/api/v1/auth/sync")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(syncReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.supabaseAuthUserId").value(supabaseUid.toString()))
                .andExpect(jsonPath("$.data.role").value("ROLE_FARMER"))
                .andExpect(jsonPath("$.data.mobileNumber").value("9876543210"))
                .andExpect(jsonPath("$.data.district").value("Nashik"));

        User saved = userRepository.findBySupabaseAuthUserId(supabaseUid).orElseThrow();
        assertThat(saved.getPasswordHash()).isNull();
        assertThat(saved.getRole()).isEqualTo(UserRole.ROLE_FARMER);
    }

    @Test
    @DisplayName("3. Unverified email claim cannot link to pre-seeded administrator account")
    void testUnverifiedEmailCannotHijackAdminAccount() throws Exception {
        UUID attackerUid = UUID.randomUUID();
        String unverifiedToken = SupabaseTestJwtSupport.mintToken(attackerUid, "admin@smartkrishi.gov.in", false);

        mockMvc.perform(get("/api/v1/auth/me")
                        .header("Authorization", "Bearer " + unverifiedToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.role").value("ROLE_FARMER"));
    }

    @Test
    @DisplayName("4. Duplicate mobile number rejected on /api/v1/auth/sync")
    void testDuplicateMobileRejectedOnSync() throws Exception {
        User existing = new User(UUID.randomUUID(), "Existing Farmer", "existing@example.com", "9876543210", PreferredLanguage.MR, UserRole.ROLE_FARMER);
        userRepository.save(existing);

        UUID newUid = UUID.randomUUID();
        String newToken = SupabaseTestJwtSupport.mintToken(newUid, "new.farmer@example.com");

        SupabaseSyncRequest req = new SupabaseSyncRequest();
        req.setFullName("New Farmer");
        req.setMobileNumber("9876543210");

        mockMvc.perform(post("/api/v1/auth/sync")
                        .header("Authorization", "Bearer " + newToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));
    }

    @Test
    @DisplayName("5. Invalid, expired, wrong-issuer, wrong-audience, and untrusted JWTs are rejected with 401")
    void testInvalidJwtVariantsRejected() throws Exception {
        UUID uid = UUID.randomUUID();

        for (String badToken : new String[]{
                "invalid.jwt.token",
                SupabaseTestJwtSupport.mintExpiredToken(uid, "expired@example.com"),
                SupabaseTestJwtSupport.mintWrongIssuerToken(uid, "issuer@example.com"),
                SupabaseTestJwtSupport.mintWrongAudienceToken(uid, "aud@example.com"),
                SupabaseTestJwtSupport.mintUntrustedSignatureToken(uid, "sig@example.com")
        }) {
            mockMvc.perform(get("/api/v1/auth/me")
                            .header("Authorization", "Bearer " + badToken))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.success").value(false));
        }
    }

    @Test
    @DisplayName("6. /api/v1/auth/me with verified Supabase JWT vs without JWT")
    void testGetCurrentUserWithAndWithoutJwt() throws Exception {
        UUID uid = UUID.randomUUID();
        User user = new User(uid, "Ramesh Patil", "ramesh.me@example.com", "9876543211", PreferredLanguage.MR, UserRole.ROLE_FARMER);
        userRepository.save(user);

        String token = SupabaseTestJwtSupport.mintToken(user);

        mockMvc.perform(get("/api/v1/auth/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false));

        mockMvc.perform(get("/api/v1/auth/me")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.fullName").value("Ramesh Patil"))
                .andExpect(jsonPath("$.data.mobileNumber").value("9876543211"))
                .andExpect(jsonPath("$.data.role").value("ROLE_FARMER"));
    }

    @Test
    @DisplayName("7. Farmer vs Admin role protection with Supabase JWTs & legacy auth deprecation")
    void testRoleBasedAuthorizationAndLegacyEndpoints() throws Exception {
        User farmerUser = new User(UUID.randomUUID(), "Farmer User", "farmer.role@example.com", "9111111111", PreferredLanguage.MR, UserRole.ROLE_FARMER);
        userRepository.save(farmerUser);

        User adminUser = userRepository.findByRole(UserRole.ROLE_ADMIN).stream().findFirst().orElseGet(() ->
                userRepository.save(new User(UUID.randomUUID(), "Admin User", "admin.role@smartkrishi.gov.in", "9999999998", PreferredLanguage.EN, UserRole.ROLE_ADMIN))
        );
        if (adminUser.getSupabaseAuthUserId() == null) {
            adminUser.setSupabaseAuthUserId(UUID.randomUUID());
            adminUser = userRepository.save(adminUser);
        }

        String farmerToken = SupabaseTestJwtSupport.mintToken(farmerUser);
        String adminToken = SupabaseTestJwtSupport.mintToken(adminUser);

        mockMvc.perform(get("/api/v1/admin/test")
                        .header("Authorization", "Bearer " + farmerToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.success").value(false));

        mockMvc.perform(get("/api/v1/admin/test")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));

        mockMvc.perform(post("/api/v1/auth/register-admin")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isGone());
    }

    @Test
    @DisplayName("8. Anonymous tokens are rejected (401) and real login/logout & role isolation work end-to-end")
    void testAnonymousRejectedAndRealLoginLogoutIsolation() throws Exception {
        UUID guestUid = UUID.randomUUID();
        String guestToken = SupabaseTestJwtSupport.mintAnonymousToken(guestUid);

        // 1. Anonymous guest JWT is rejected when anonymousAuthEnabled=false
        mockMvc.perform(post("/api/v1/auth/sync")
                        .header("Authorization", "Bearer " + guestToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false));

        mockMvc.perform(get("/api/v1/auth/me")
                        .header("Authorization", "Bearer " + guestToken))
                .andExpect(status().isUnauthorized());

        // 2. Valid farmer login sync + profile + logout audit closure
        UUID farmerUid = UUID.randomUUID();
        String farmerToken = SupabaseTestJwtSupport.mintToken(farmerUid, "suresh.farmer@example.com");

        SupabaseSyncRequest syncReq = new SupabaseSyncRequest();
        syncReq.setFullName("Suresh Deshmukh");
        syncReq.setMobileNumber("9822112233");
        syncReq.setPreferredLanguage(PreferredLanguage.MR);
        syncReq.setState("Maharashtra");
        syncReq.setDistrict("Satara");
        syncReq.setRecordLogin(true);

        mockMvc.perform(post("/api/v1/auth/sync")
                        .header("Authorization", "Bearer " + farmerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(syncReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.role").value("ROLE_FARMER"))
                .andExpect(jsonPath("$.data.district").value("Satara"));

        mockMvc.perform(get("/api/v1/farmer/profile")
                        .header("Authorization", "Bearer " + farmerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.district").value("Satara"));

        // 3. Farmer cannot access admin APIs (403); Admin cannot access farmer-only profile API (403)
        User adminUser = userRepository.findByRole(UserRole.ROLE_ADMIN).stream().findFirst().orElseGet(() ->
                userRepository.save(new User(UUID.randomUUID(), "Admin User", "admin.iso@smartkrishi.gov.in", "9999999997", PreferredLanguage.EN, UserRole.ROLE_ADMIN))
        );
        if (adminUser.getSupabaseAuthUserId() == null) {
            adminUser.setSupabaseAuthUserId(UUID.randomUUID());
            adminUser = userRepository.save(adminUser);
        }
        String adminToken = SupabaseTestJwtSupport.mintToken(adminUser);

        mockMvc.perform(get("/api/v1/admin/users")
                        .header("Authorization", "Bearer " + farmerToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/farmer/profile")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/admin/users")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());

        // 4. Logout closes active session audit row cleanly
        mockMvc.perform(post("/api/v1/auth/logout")
                        .header("Authorization", "Bearer " + farmerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data").value("LOGGED_OUT"));

        User syncedFarmer = userRepository.findBySupabaseAuthUserId(farmerUid).orElseThrow();
        assertThat(userLoginActivityRepository.findByUserIdOrderByLoginTimeDesc(syncedFarmer.getId()))
                .isNotEmpty()
                .allSatisfy(act -> assertThat(act.getLogoutTime()).isNotNull());

        // 5. Unauthenticated access to protected routes is rejected (401)
        mockMvc.perform(get("/api/v1/farmer/profile")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/admin/users")).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("9. Repeat login after logout retrieves the exact same user and profile without duplicating rows")
    void testRepeatLoginPreservesSingleUserAndProfile() throws Exception {
        UUID farmerUid = UUID.randomUUID();
        String firstToken = SupabaseTestJwtSupport.mintToken(farmerUid, "kavita.patil@example.com");

        SupabaseSyncRequest registrationSync = new SupabaseSyncRequest();
        registrationSync.setFullName("Kavita Patil");
        registrationSync.setMobileNumber("9811223344");
        registrationSync.setPreferredLanguage(PreferredLanguage.MR);
        registrationSync.setState("Maharashtra");
        registrationSync.setDistrict("Kolhapur");
        registrationSync.setTaluka("Karvir");
        registrationSync.setPrimaryCrops("Sugarcane, Soybean");
        registrationSync.setRecordLogin(true);

        mockMvc.perform(post("/api/v1/auth/sync")
                        .header("Authorization", "Bearer " + firstToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(registrationSync)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.district").value("Kolhapur"))
                .andExpect(jsonPath("$.data.primaryCrops").value("Sugarcane, Soybean"));

        User initialUser = userRepository.findBySupabaseAuthUserId(farmerUid).orElseThrow();
        long initialCount = userRepository.count();

        // Logout closes initial login activity
        mockMvc.perform(post("/api/v1/auth/logout")
                        .header("Authorization", "Bearer " + firstToken))
                .andExpect(status().isOk());

        // Subsequent login from another browser/device with empty sync payload ({}, recordLogin=true)
        String secondToken = SupabaseTestJwtSupport.mintToken(farmerUid, "kavita.patil@example.com");
        SupabaseSyncRequest subsequentLoginSync = new SupabaseSyncRequest();
        subsequentLoginSync.setRecordLogin(true);

        mockMvc.perform(post("/api/v1/auth/sync")
                        .header("Authorization", "Bearer " + secondToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(subsequentLoginSync)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.userId").value(initialUser.getId()))
                .andExpect(jsonPath("$.data.fullName").value("Kavita Patil"))
                .andExpect(jsonPath("$.data.mobileNumber").value("9811223344"))
                .andExpect(jsonPath("$.data.district").value("Kolhapur"))
                .andExpect(jsonPath("$.data.taluka").value("Karvir"))
                .andExpect(jsonPath("$.data.primaryCrops").value("Sugarcane, Soybean"));

        assertThat(userRepository.count()).isEqualTo(initialCount);
        assertThat(userLoginActivityRepository.findByUserIdOrderByLoginTimeDesc(initialUser.getId()))
                .hasSize(2);
    }
}
