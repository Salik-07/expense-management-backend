package com.salik.expensemanagement.security;

import com.salik.expensemanagement.dto.response.ErrorResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * 401 UNAUTHORIZED: "we don't know who you are".
 *
 * Called by Spring Security when a protected URL is requested by an anonymous caller:
 * no token, or a token the JwtAuthenticationFilter rejected (changed, expired, user deactivated).
 *
 * Why not GlobalExceptionHandler? This happens inside the security filters, before any controller
 * runs, so @RestControllerAdvice never sees it. We write the same JSON shape by hand instead.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RestAuthenticationEntryPoint implements AuthenticationEntryPoint {

    private final JsonMapper jsonMapper; // Spring Boot's own Jackson mapper, so dates look like everywhere else

    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response,
                         AuthenticationException authException) throws IOException {
        log.warn("Unauthorized request to {} {}", request.getMethod(), request.getRequestURI());

        ErrorResponse body = ErrorResponse.of(HttpStatus.UNAUTHORIZED,
                "Authentication required: send a valid token as 'Authorization: Bearer <token>'",
                request.getRequestURI());
        response.setStatus(HttpStatus.UNAUTHORIZED.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        jsonMapper.writeValue(response.getOutputStream(), body);
    }
}
