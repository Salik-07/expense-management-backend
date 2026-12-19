package com.salik.expensemanagement.security;

import com.salik.expensemanagement.service.RevokedTokenService;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Runs once on every request, before Spring Security decides whether the request is allowed.
 *
 * 1. Looks for the header "Authorization: Bearer <token>". No header → does nothing.
 * 2. Checks the token with JwtService (signature + expiry) and gets the email from it.
 * 3. Refuses the token if the user logged out with it (its id is in revoked_tokens).
 * 4. Loads that user from MongoDB, so a deactivated user, or a changed role, takes effect at once.
 * 5. Puts the user into the SecurityContext: "this request comes from Ali, ROLE_EMPLOYEE".
 *
 * It never rejects a request itself. A missing or bad token just leaves the request anonymous;
 * the URL rules in SecurityConfig then answer 401 for protected URLs, while public ones
 * (register, login) still work.
 *
 * Not a @Component on purpose: SecurityConfig creates it and places it in the security chain.
 * As a @Component, Spring Boot would also register it as a normal servlet filter.
 */
@Slf4j
@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final JwtService jwtService;
    private final UserDetailsService userDetailsService;
    private final RevokedTokenService revokedTokenService;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {

        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header == null || !header.startsWith(JwtService.BEARER_PREFIX)) {
            chain.doFilter(request, response); // no token: carry on as an anonymous request
            return;
        }

        String token = header.substring(JwtService.BEARER_PREFIX.length()).trim();
        try {
            String email = jwtService.extractEmail(token);

            if (revokedTokenService.isRevoked(jwtService.extractTokenId(token))) {
                // Signature and expiry are fine, but the user logged out with this token (D16)
                log.debug("JWT rejected: token was logged out");
            } else {
                UserDetails user = userDetailsService.loadUserByUsername(email);

                if (user.isEnabled()) {
                    UsernamePasswordAuthenticationToken authentication =
                            UsernamePasswordAuthenticationToken.authenticated(user, null, user.getAuthorities());
                    // Extra request info (e.g. the caller's IP address) kept with the login
                    authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
                    SecurityContextHolder.getContext().setAuthentication(authentication);
                } else {
                    log.debug("JWT rejected: user is deactivated");
                }
            }
        } catch (JwtException | IllegalArgumentException | UsernameNotFoundException ex) {
            // Changed, expired or malformed token, or the user was deleted.
            // Only the reason is logged, never the token: whoever has it could log in as that user.
            log.debug("JWT rejected: {}", ex.getClass().getSimpleName());
            SecurityContextHolder.clearContext();
        }

        chain.doFilter(request, response);
    }
}
