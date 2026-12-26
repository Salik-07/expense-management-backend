package com.salik.expensemanagement.controller;

import com.salik.expensemanagement.dto.response.MonthlySummaryResponse;
import com.salik.expensemanagement.dto.response.ReportJobResponse;
import com.salik.expensemanagement.dto.response.SystemReportResponse;
import com.salik.expensemanagement.dto.response.SystemReportResponse.CategoryAmount;
import com.salik.expensemanagement.exception.ResourceNotFoundException;
import com.salik.expensemanagement.model.ExpenseCategory;
import com.salik.expensemanagement.model.ExpenseStatus;
import com.salik.expensemanagement.model.ReportStatus;
import com.salik.expensemanagement.model.Role;
import com.salik.expensemanagement.model.User;
import com.salik.expensemanagement.security.CustomUserDetails;
import com.salik.expensemanagement.security.JwtService;
import com.salik.expensemanagement.security.RestAccessDeniedHandler;
import com.salik.expensemanagement.security.RestAuthenticationEntryPoint;
import com.salik.expensemanagement.security.SecurityConfig;
import com.salik.expensemanagement.service.ReportJobService;
import com.salik.expensemanagement.service.ReportService;
import com.salik.expensemanagement.service.RevokedTokenService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Web-layer tests for ReportController, with the real security setup (JWT filter + URL rules).
 * ReportService is a mock, so these tests check status codes, JSON, validation and who may call it.
 */
@WebMvcTest(ReportController.class)
@Import({SecurityConfig.class, RestAuthenticationEntryPoint.class, RestAccessDeniedHandler.class})
class ReportControllerTest {

    private static final String MONTHLY_URL = "/api/reports/expenses/monthly";
    private static final String GENERATE_URL = "/api/reports/expenses/monthly/generate";
    private static final String ALI_TOKEN = "ali-token";
    private static final String SARA_TOKEN = "sara-token";
    private static final String ADMIN_TOKEN = "admin-token";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ReportService reportService;

    @MockitoBean
    private ReportJobService reportJobService;

    // Needed by SecurityConfig and the JWT filter
    @MockitoBean
    private JwtService jwtService;

    @MockitoBean
    private UserDetailsService userDetailsService;

    @MockitoBean
    private RevokedTokenService revokedTokenService;

    @BeforeEach
    void scriptTokens() {
        givenToken(ALI_TOKEN, "ali-id", "ali@example.com", Role.EMPLOYEE);
        givenToken(SARA_TOKEN, "sara-id", "manager@example.com", Role.MANAGER);
        givenToken(ADMIN_TOKEN, "admin-id", "admin@example.com", Role.ADMIN);
    }

    @Test
    void monthly_manager_returns200WithTheSummaryInTheBriefsShape() throws Exception {
        when(reportService.getMonthlySummary(2026, 12)).thenReturn(decemberSummary());

        mockMvc.perform(get(MONTHLY_URL).param("year", "2026").param("month", "12")
                        .header("Authorization", "Bearer " + SARA_TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.year").value(2026))
                .andExpect(jsonPath("$.month").value(12))
                .andExpect(jsonPath("$.totalExpenses").value(5))
                .andExpect(jsonPath("$.categorySummary.TRAVEL").value(70000.00))
                // jsonPath reads numbers as doubles (150000.5), so check the raw JSON for the 2 decimals
                .andExpect(content().string(containsString("\"totalAmount\":150000.50")))
                .andExpect(content().string(containsString("\"approvedAmount\":100000.00")));
    }

    @Test
    void monthly_admin_returns200() throws Exception {
        when(reportService.getMonthlySummary(2026, 12)).thenReturn(decemberSummary());

        mockMvc.perform(get(MONTHLY_URL).param("year", "2026").param("month", "12")
                        .header("Authorization", "Bearer " + ADMIN_TOKEN))
                .andExpect(status().isOk());
    }

    @Test
    void monthly_monthOutside1To12_returns400AndSkipsService() throws Exception {
        for (String month : new String[] {"13", "0"}) {
            mockMvc.perform(get(MONTHLY_URL).param("year", "2026").param("month", month)
                            .header("Authorization", "Bearer " + SARA_TOKEN))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.month").value("Month must be between 1 and 12"));
        }
        verify(reportService, never()).getMonthlySummary(anyInt(), anyInt());
    }

    @Test
    void monthly_yearOutside2000To2100_returns400() throws Exception {
        mockMvc.perform(get(MONTHLY_URL).param("year", "1500").param("month", "12")
                        .header("Authorization", "Bearer " + SARA_TOKEN))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.year").value("Year must be between 2000 and 2100"));
    }

    @Test
    void monthly_missingMonth_returns400() throws Exception {
        mockMvc.perform(get(MONTHLY_URL).param("year", "2026")
                        .header("Authorization", "Bearer " + SARA_TOKEN))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Required parameter 'month' is not present."));
    }

    @Test
    void monthly_monthNotANumber_returns400() throws Exception {
        mockMvc.perform(get(MONTHLY_URL).param("year", "2026").param("month", "abc")
                        .header("Authorization", "Bearer " + SARA_TOKEN))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.month").value("Must be a whole number, e.g. 12"));
    }

    @Test
    void monthly_employee_returns403() throws Exception {
        mockMvc.perform(get(MONTHLY_URL).param("year", "2026").param("month", "12")
                        .header("Authorization", "Bearer " + ALI_TOKEN))
                .andExpect(status().isForbidden());

        verify(reportService, never()).getMonthlySummary(anyInt(), anyInt());
    }

    @Test
    void monthly_noToken_returns401() throws Exception {
        mockMvc.perform(get(MONTHLY_URL).param("year", "2026").param("month", "12"))
                .andExpect(status().isUnauthorized());
    }

    // ---------- POST /api/reports/expenses/monthly/generate ----------

    @Test
    void generate_manager_returns202WithLocationAndThePendingJob() throws Exception {
        when(reportJobService.startMonthlyJob(eq(2026), eq(12), any(CustomUserDetails.class)))
                .thenReturn(job(ReportStatus.PENDING, null, null));

        mockMvc.perform(post(GENERATE_URL).param("year", "2026").param("month", "12")
                        .header("Authorization", "Bearer " + SARA_TOKEN))
                .andExpect(status().isAccepted())
                .andExpect(header().string("Location", "http://localhost/api/reports/jobs/job-1"))
                .andExpect(jsonPath("$.id").value("job-1"))
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.result").isEmpty());

        // The job is started for the logged-in user from the token
        verify(reportJobService).startMonthlyJob(eq(2026), eq(12), argThat(user -> user.getId().equals("sara-id")));
    }

    @Test
    void generate_monthOutside1To12_returns400AndStartsNoJob() throws Exception {
        mockMvc.perform(post(GENERATE_URL).param("year", "2026").param("month", "13")
                        .header("Authorization", "Bearer " + SARA_TOKEN))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.month").value("Month must be between 1 and 12"));

        verify(reportJobService, never()).startMonthlyJob(anyInt(), anyInt(), any());
    }

    @Test
    void generate_queueFull_returns503() throws Exception {
        when(reportJobService.startMonthlyJob(eq(2026), eq(12), any(CustomUserDetails.class)))
                .thenThrow(new TaskRejectedException("queue full"));

        mockMvc.perform(post(GENERATE_URL).param("year", "2026").param("month", "12")
                        .header("Authorization", "Bearer " + SARA_TOKEN))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.message").value("Too many reports are being generated. Try again later"));
    }

    @Test
    void generate_employee_returns403() throws Exception {
        mockMvc.perform(post(GENERATE_URL).param("year", "2026").param("month", "12")
                        .header("Authorization", "Bearer " + ALI_TOKEN))
                .andExpect(status().isForbidden());

        verify(reportJobService, never()).startMonthlyJob(anyInt(), anyInt(), any());
    }

    // ---------- GET /api/reports/jobs/{jobId} ----------

    @Test
    void getJob_completed_returns200WithTheResult() throws Exception {
        when(reportJobService.getJob("job-1")).thenReturn(job(ReportStatus.COMPLETED, decemberSummary(), null));

        mockMvc.perform(get("/api/reports/jobs/job-1").header("Authorization", "Bearer " + ADMIN_TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.result.totalExpenses").value(5))
                .andExpect(content().string(containsString("\"totalAmount\":150000.50")));
    }

    @Test
    void getJob_failed_returns200WithTheShortMessage() throws Exception {
        when(reportJobService.getJob("job-1"))
                .thenReturn(job(ReportStatus.FAILED, null, "Report generation failed"));

        mockMvc.perform(get("/api/reports/jobs/job-1").header("Authorization", "Bearer " + SARA_TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("FAILED"))
                .andExpect(jsonPath("$.errorMessage").value("Report generation failed"));
    }

    @Test
    void getJob_unknownId_returns404() throws Exception {
        when(reportJobService.getJob("nope")).thenThrow(new ResourceNotFoundException("Report job", "nope"));

        mockMvc.perform(get("/api/reports/jobs/nope").header("Authorization", "Bearer " + SARA_TOKEN))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Report job not found with id nope"));
    }

    @Test
    void getJob_employee_returns403() throws Exception {
        mockMvc.perform(get("/api/reports/jobs/job-1").header("Authorization", "Bearer " + ALI_TOKEN))
                .andExpect(status().isForbidden());
    }

    // ---------- GET /api/reports/system ----------

    @Test
    void system_admin_returns200WithTheReport() throws Exception {
        Map<Role, Long> users = new EnumMap<>(Role.class);
        users.put(Role.EMPLOYEE, 2L);
        users.put(Role.MANAGER, 1L);
        users.put(Role.ADMIN, 1L);
        Map<ExpenseStatus, Long> counts = new EnumMap<>(ExpenseStatus.class);
        counts.put(ExpenseStatus.APPROVED, 2L);
        Map<ExpenseStatus, BigDecimal> amounts = new EnumMap<>(ExpenseStatus.class);
        amounts.put(ExpenseStatus.APPROVED, new BigDecimal("58000.00"));
        when(reportService.getSystemReport()).thenReturn(new SystemReportResponse(users, counts, amounts,
                List.of(new CategoryAmount(ExpenseCategory.TRAVEL, new BigDecimal("51000.00")))));

        mockMvc.perform(get("/api/reports/system").header("Authorization", "Bearer " + ADMIN_TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.usersByRole.EMPLOYEE").value(2))
                .andExpect(jsonPath("$.expensesByStatus.APPROVED").value(2))
                .andExpect(jsonPath("$.topCategories[0].category").value("TRAVEL"))
                .andExpect(content().string(containsString("\"APPROVED\":58000.00")))
                .andExpect(content().string(containsString("\"amount\":51000.00")));
    }

    @Test
    void system_managerOrEmployee_returns403() throws Exception {
        for (String token : new String[] {SARA_TOKEN, ALI_TOKEN}) {
            mockMvc.perform(get("/api/reports/system").header("Authorization", "Bearer " + token))
                    .andExpect(status().isForbidden());
        }
        verify(reportService, never()).getSystemReport();
    }

    @Test
    void system_noToken_returns401() throws Exception {
        mockMvc.perform(get("/api/reports/system")).andExpect(status().isUnauthorized());
    }

    private void givenToken(String token, String id, String email, Role role) {
        when(jwtService.extractEmail(token)).thenReturn(email);
        when(userDetailsService.loadUserByUsername(email)).thenReturn(new CustomUserDetails(
                new User(id, "Test User", email, "$2a$10$hash", role, true, Instant.now())));
    }

    private static ReportJobResponse job(ReportStatus status, MonthlySummaryResponse result, String errorMessage) {
        boolean done = status == ReportStatus.COMPLETED || status == ReportStatus.FAILED;
        return new ReportJobResponse("job-1", 2026, 12, status, "sara-id", result, errorMessage,
                Instant.parse("2026-12-22T10:00:00Z"), done ? Instant.parse("2026-12-22T10:00:00.840Z") : null);
    }

    private static MonthlySummaryResponse decemberSummary() {
        Map<ExpenseCategory, BigDecimal> categories = new EnumMap<>(ExpenseCategory.class);
        categories.put(ExpenseCategory.TRAVEL, new BigDecimal("70000.00"));
        categories.put(ExpenseCategory.FOOD, new BigDecimal("30000.50"));
        categories.put(ExpenseCategory.TRAINING, new BigDecimal("50000.00"));
        return new MonthlySummaryResponse(2026, 12, 5, new BigDecimal("150000.50"), new BigDecimal("100000.00"),
                new BigDecimal("20000.00"), new BigDecimal("30000.50"), categories);
    }
}
