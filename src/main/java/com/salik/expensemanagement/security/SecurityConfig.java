package com.salik.expensemanagement.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.UserDetailsService;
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
     * Checks an email + password during login (used by the login endpoint in the next task).
     *
     * DAO stands for Data Access Object, an old name for "the code that reads data from storage."
     * Our repositories do that job.
     *
     * DaoAuthenticationProvider is the login checker that gets the user from our own data,
     * through CustomUserDetailsService and MongoDB. It then compares the password itself.
     *
     * DaoAuthenticationProvider does the work:
     *   1. loads the user with our CustomUserDetailsService
     *   2. refuses a deactivated user (isEnabled() == false)
     *   3. compares the typed password with the stored hash using the PasswordEncoder below
     * Any failure throws an AuthenticationException; an unknown email becomes the same
     * BadCredentialsException as a wrong password (D13).
     */
    @Bean
    public AuthenticationManager authenticationManager(UserDetailsService userDetailsService,
                                                       PasswordEncoder passwordEncoder) {
        DaoAuthenticationProvider provider = new DaoAuthenticationProvider(userDetailsService);
        provider.setPasswordEncoder(passwordEncoder);
        // ProviderManager is Spring's standard AuthenticationManager. It holds a list of login checkers
        // (providers) and asks each one in turn until one can handle the login.
        // We only have one provider, our DaoAuthenticationProvider, so new ProviderManager(provider)
        // creates a manager whose only job is to pass each login to it. The login endpoint then calls
        // authenticationManager.authenticate(...) and doesn't need to know which provider did the checking.
        return new ProviderManager(provider);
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
