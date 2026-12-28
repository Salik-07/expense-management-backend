package com.salik.expensemanagement.security;

import com.salik.expensemanagement.service.RevokedTokenService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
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
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

/**
 * Security settings: who may call which URL.
 *
 * Authorization happens in two layers (guide §5.5):
 *   1. URL rules here decide which ROLE may call an endpoint (e.g. only managers and admins approve).
 *   2. Services decide whether THIS user may touch THIS expense (e.g. only its owner may edit it).
 *      That depends on the data, so it can't be a URL rule.
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http, JwtService jwtService,
                                           UserDetailsService userDetailsService,
                                           RevokedTokenService revokedTokenService,
                                           RestAuthenticationEntryPoint authenticationEntryPoint,
                                           RestAccessDeniedHandler accessDeniedHandler) throws Exception {
        http
                // CSRF protects cookie-based logins. We use tokens in a header, not cookies, so it's not needed.
                .csrf(csrf -> csrf.disable())
                // Stateless: the server keeps no login session; every request must prove who it is.
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                // We don't use Spring's built-in login page or browser login pop-up.
                .formLogin(form -> form.disable())
                .httpBasic(basic -> basic.disable())
                .authorizeHttpRequests(auth -> auth
                        // Rules are checked top to bottom and the FIRST match wins,
                        // so specific URLs (/api/expenses/my) must come before general ones (/api/expenses/*).
                        // "*" matches one part of the path (an id); "**" matches everything below.
                        // hasRole("ADMIN") checks for the authority "ROLE_ADMIN" (see CustomUserDetails).

                        // Logout needs a valid token (it blocks that token). It must come before the
                        // public /api/auth/** rule below, or that rule would match first.
                        .requestMatchers(HttpMethod.POST, "/api/auth/logout").authenticated()

                        // Public: register, login, refresh.
                        // /error must stay open, or errors on public URLs turn into confusing 401/403s.
                        .requestMatchers("/api/auth/**", "/error").permitAll()

                        // Public: the Swagger UI page and the API description it reads (/v3/api-docs).
                        // They only show which endpoints exist; trying a protected one from the page
                        // still needs a token, pasted in with the page's "Authorize" button.
                        .requestMatchers("/swagger-ui.html", "/swagger-ui/**", "/v3/api-docs/**").permitAll()

                        // Employees submit and manage their own expenses (the service checks "own")
                        .requestMatchers(HttpMethod.POST, "/api/expenses").hasRole("EMPLOYEE")
                        .requestMatchers(HttpMethod.GET, "/api/expenses/my").hasRole("EMPLOYEE")
                        .requestMatchers(HttpMethod.PUT, "/api/expenses/*").hasRole("EMPLOYEE")
                        .requestMatchers(HttpMethod.PATCH, "/api/expenses/*/cancel").hasRole("EMPLOYEE")

                        // Managers and admins review
                        .requestMatchers(HttpMethod.GET, "/api/expenses/pending").hasAnyRole("MANAGER", "ADMIN")
                        .requestMatchers(HttpMethod.PATCH, "/api/expenses/*/approve", "/api/expenses/*/reject")
                                .hasAnyRole("MANAGER", "ADMIN")

                        // Only admins delete expenses
                        .requestMatchers(HttpMethod.DELETE, "/api/expenses/*").hasRole("ADMIN")

                        // Reports: the system-wide one is admin-only, the rest are for managers and admins
                        .requestMatchers("/api/reports/system").hasRole("ADMIN")
                        .requestMatchers("/api/reports/**").hasAnyRole("MANAGER", "ADMIN")

                        // User management
                        .requestMatchers("/api/admin/**").hasRole("ADMIN")

                        // Everything else just needs a login, e.g. GET /api/expenses/{id} and GET /api/expenses:
                        // every role may call them, and the service limits employees to their own expenses.
                        .anyRequest().authenticated())
                // When a URL rule refuses a request, answer with our JSON instead of Spring's empty 403:
                //   not logged in (no token, bad or expired token) → 401 from the entry point
                //   logged in, but the role isn't allowed          → 403 from the access denied handler
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint(authenticationEntryPoint)
                        .accessDeniedHandler(accessDeniedHandler))
                // Check the "Authorization: Bearer <token>" header before Spring's own login filter,
                // so the user is known by the time the URL rules are checked.
                //
                // 1. addFilterBefore(...): putting our check in the right place
                //
                // Every request walks past a line of checkpoints (filters) before it reaches a controller,
                // in a fixed order. Spring Security builds this line at start-up from this method.
                // The real line in our app:
                //
                //    1  DisableEncodeUrlFilter
                //    2  WebAsyncManagerIntegrationFilter
                //    3  SecurityContextHolderFilter
                //    4  HeaderWriterFilter
                //    5  LogoutFilter
                //    6  JwtAuthenticationFilter        <- ours
                //    7  RequestCacheAwareFilter
                //    8  SecurityContextHolderAwareRequestFilter
                //    9  AnonymousAuthenticationFilter
                //   10  SessionManagementFilter
                //   11  ExceptionTranslationFilter
                //   12  AuthorizationFilter            <- the URL rules
                //
                // Our JWT filter (number 6)
                //   - The code is ours: security/JwtAuthenticationFilter.java.
                //   - addFilterBefore(...) below put it into the list.
                //
                // The URL rules (number 12, AuthorizationFilter)
                //   - This class comes from the Spring Security library.
                //   - The rules inside it are ours: Spring builds it from the .authorizeHttpRequests(...)
                //     block above (/api/auth/** open, everything else needs a login). It runs last, so by
                //     then our filter has already said who the user is.
                //
                // The URL rules have to know who is asking, for example "only logged-in users may open
                // /api/expenses". Our filter is what finds that out, from the token. So our filter must
                // stand earlier in the line than the rules. If it ran after them, every request would
                // look anonymous and be refused.
                //
                // Spring's login filter (UsernamePasswordAuthenticationFilter)
                //   - It isn't in the list.
                //   - It handles Spring's built-in login form, which we turned off with
                //     .formLogin(form -> form.disable()). Our login goes through AuthController instead.
                //
                // 2. Why it isn't a @Component
                //
                // There are really two lines of checkpoints:
                //   - the general web line, for every request;
                //   - the security line, which sits inside it.
                //
                // Spring Boot has an automatic habit: any filter that is a bean (a @Component) gets added
                // to the general line by itself.
                //
                // So if our filter were a @Component:
                //   - addFilterBefore would put it in the security line, and
                //   - Spring Boot would also add it to the general line.
                //
                // It would stand in two places, and every request would pass it twice. It would still work,
                // because OncePerRequestFilter skips the second pass, but it's confusing and wasteful.
                //
                // Instead, SecurityConfig creates it itself with new JwtAuthenticationFilter(...). Then it's
                // not a bean, Spring Boot doesn't auto-add it anywhere, and it stands only in the security
                // line, where we put it.
                .addFilterBefore(new JwtAuthenticationFilter(jwtService, userDetailsService, revokedTokenService),
                        UsernamePasswordAuthenticationFilter.class);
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
     * BadCredentialsException as a wrong password.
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
