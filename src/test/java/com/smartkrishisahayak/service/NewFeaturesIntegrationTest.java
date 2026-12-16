package com.smartkrishisahayak.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartkrishisahayak.dto.request.AdminReportUpdateRequest;
import com.smartkrishisahayak.dto.request.SupabaseSyncRequest;
import com.smartkrishisahayak.dto.request.UserReportCreateRequest;
import com.smartkrishisahayak.entity.User;
import com.smartkrishisahayak.entity.enums.PreferredLanguage;
import com.smartkrishisahayak.entity.enums.ReportCategory;
import com.smartkrishisahayak.entity.enums.ReportStatus;
import com.smartkrishisahayak.entity.enums.UserRole;
import com.smartkrishisahayak.repository.UserLoginActivityRepository;
import com.smartkrishisahayak.repository.UserReportRepository;
import com.smartkrishisahayak.repository.UserRepository;
import com.smartkrishisahayak.security.SupabaseTestJwtSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class NewFeaturesIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private UserReportRepository reportRepository;

    @Autowired
    private UserLoginActivityRepository activityRepository;

    private User farmerUser;
    private User adminUser;
    private String farmerToken;
    private String adminToken;

    @BeforeEach
    void setUp() {
        reportRepository.deleteAll();
        activityRepository.deleteAll();
        userRepository.findAll().stream()
                .filter(u -> !"9999999999".equals(u.getMobileNumber()))
                .forEach(userRepository::delete);

        farmerUser = new User(UUID.randomUUID(), "Suresh Patil", "suresh@farmer.com", "9898989898", PreferredLanguage.MR, UserRole.ROLE_FARMER);
        farmerUser = userRepository.save(farmerUser);
        farmerToken = SupabaseTestJwtSupport.mintToken(farmerUser);

        adminUser = userRepository.findByMobileNumber("9999999999")
                .orElseGet(() -> userRepository.save(
                        new User(UUID.randomUUID(), "System Admin", "admin@smartkrishi.gov.in", "9999999999", PreferredLanguage.EN, UserRole.ROLE_ADMIN)
                ));
        if (adminUser.getSupabaseAuthUserId() == null) {
            adminUser.setSupabaseAuthUserId(UUID.randomUUID());
            adminUser = userRepository.save(adminUser);
        }
        adminToken = SupabaseTestJwtSupport.mintToken(adminUser);
    }

    @Test
    @DisplayName("1. Server-side Admin role assignment allows Admin only and forbids Farmer")
    void testAdminRoleAssignment() throws Exception {
        mockMvc.perform(put("/api/v1/admin/users/" + farmerUser.getId() + "/role")
                        .header("Authorization", "Bearer " + farmerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("role", "ROLE_ADMIN"))))
                .andExpect(status().isForbidden());

        mockMvc.perform(put("/api/v1/admin/users/" + farmerUser.getId() + "/role")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("role", "ROLE_ADMIN"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.role").value("ROLE_ADMIN"));
    }

    @Test
    @DisplayName("2. User Complaint / Report Submission & Admin Resolution")
    void testUserReportLifecycle() throws Exception {
        UserReportCreateRequest createReq = new UserReportCreateRequest(
                ReportCategory.TECHNICAL_ISSUE,
                "Weather advisory not updating",
                "The weather tab showed an error when trying to fetch rainfall data for Pune district."
        );

        String responseJson = mockMvc.perform(post("/api/v1/reports")
                        .header("Authorization", "Bearer " + farmerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(createReq)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.status").value("PENDING"))
                .andExpect(jsonPath("$.data.title").value("Weather advisory not updating"))
                .andReturn().getResponse().getContentAsString();

        Long reportId = objectMapper.readTree(responseJson).path("data").path("id").asLong();

        mockMvc.perform(get("/api/v1/reports/my")
                        .header("Authorization", "Bearer " + farmerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1));

        mockMvc.perform(get("/api/v1/admin/reports")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1));

        AdminReportUpdateRequest updateReq = new AdminReportUpdateRequest(
                ReportStatus.RESOLVED,
                "The weather server API key cache was refreshed and Pune data is now synchronized."
        );

        mockMvc.perform(put("/api/v1/admin/reports/" + reportId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(updateReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("RESOLVED"))
                .andExpect(jsonPath("$.data.adminResponse").value(org.hamcrest.Matchers.containsString("Pune data is now synchronized")));
    }

    @Test
    @DisplayName("3. Supabase Login Sync Activity Audit & Logout Duration Tracking")
    void testLoginActivityTracking() throws Exception {
        SupabaseSyncRequest syncReq = new SupabaseSyncRequest();
        syncReq.setFullName("Suresh Patil");
        syncReq.setRecordLogin(true);

        mockMvc.perform(post("/api/v1/auth/sync")
                        .header("Authorization", "Bearer " + farmerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(syncReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));

        assertThat(activityRepository.count()).isGreaterThanOrEqualTo(1);

        mockMvc.perform(post("/api/v1/auth/logout")
                        .header("Authorization", "Bearer " + farmerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value("LOGGED_OUT"));

        mockMvc.perform(get("/api/v1/admin/login-activities")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data").isArray());
    }

    @Test
    @DisplayName("4. Detailed Admin Graphical Analytics API")
    void testDetailedAdminAnalytics() throws Exception {
        mockMvc.perform(get("/api/v1/admin/analytics/detailed")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.totalFarmers").isNumber())
                .andExpect(jsonPath("$.data.totalAdmins").isNumber())
                .andExpect(jsonPath("$.data.registrationTrend").isArray())
                .andExpect(jsonPath("$.data.reportsByStatus").isMap())
                .andExpect(jsonPath("$.data.reportsByCategory").isMap())
                .andExpect(jsonPath("$.data.loginTrend").isArray());

        mockMvc.perform(get("/api/v1/admin/analytics/detailed")
                        .header("Authorization", "Bearer " + farmerToken))
                .andExpect(status().isForbidden());
    }
}
