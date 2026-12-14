package com.salik.expensemanagement.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Security settings.
 *
 * TEMPORARY version (Step 2.2): only opens the auth endpoints and locks everything else.
 * Step 2.4 replaces the rules with JWT authentication and per-role URL rules.
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
                // CSRF protects cookie-based logins. We use tokens in a header, not cookies, so it's not needed.
                .csrf(csrf -> csrf.disable())
                // Stateless: the server keeps no login session; every request must prove who it is.
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                // We don't use Spring's built-in login page or browser login pop-up.
                .formLogin(form -> form.disable())
                .httpBasic(basic -> basic.disable())
                .authorizeHttpRequests(auth -> auth
                        // Register and login must work without being logged in.
                        // /error must stay open, or errors on public URLs turn into confusing 401/403s.
                        .requestMatchers("/api/auth/**", "/error").permitAll()
                        // Everything else is locked until Step 2.4 adds real authentication.
                        .anyRequest().authenticated());
        return http.build();
    }

    /**
     * Hashes passwords with BCrypt: slow on purpose, salted, and one-way (a hash can't be turned back
     * into the password). The same password gives a different hash every time, so hashes are checked
     * with passwordEncoder.matches(raw, hash), never compared directly.
     */
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
