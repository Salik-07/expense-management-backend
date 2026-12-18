package com.salik.expensemanagement.security;

import com.salik.expensemanagement.dto.response.ErrorResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * 403 FORBIDDEN: "we know who you are, but your role may not do this".
 *
 * Called by Spring Security when a logged-in user's role fails a URL rule in SecurityConfig,
 * e.g. an EMPLOYEE calling PATCH /api/expenses/{id}/approve.
 * Like RestAuthenticationEntryPoint, it runs inside the security filters, so it writes the JSON itself.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RestAccessDeniedHandler implements AccessDeniedHandler {

    private final JsonMapper jsonMapper;

    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response,
                       AccessDeniedException accessDeniedException) throws IOException {
        log.warn("Access denied: userId={} on {} {}", currentUserId(), request.getMethod(), request.getRequestURI());

        ErrorResponse body = ErrorResponse.of(HttpStatus.FORBIDDEN,
                "You do not have permission to perform this action", request.getRequestURI());
        response.setStatus(HttpStatus.FORBIDDEN.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        jsonMapper.writeValue(response.getOutputStream(), body);
    }

    /** The id of the logged-in user, for the log (never the email). */
    private String currentUserId() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.getPrincipal() instanceof CustomUserDetails user ? user.getId() : "unknown";
    }
}
