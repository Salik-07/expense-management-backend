package com.salik.expensemanagement.controller;

import com.salik.expensemanagement.dto.response.MonthlySummaryResponse;
import com.salik.expensemanagement.model.ExpenseCategory;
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
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.EnumMap;
import java.util.Map;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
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

    private void givenToken(String token, String id, String email, Role role) {
        when(jwtService.extractEmail(token)).thenReturn(email);
        when(userDetailsService.loadUserByUsername(email)).thenReturn(new CustomUserDetails(
                new User(id, "Test User", email, "$2a$10$hash", role, true, Instant.now())));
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
