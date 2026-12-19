package com.salik.expensemanagement.config;

import com.salik.expensemanagement.model.Role;
import com.salik.expensemanagement.model.User;
import com.salik.expensemanagement.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;

/**
 * Fills an empty dev database with ready-made accounts, one per role (guide §15.3):
 *
 *   admin@example.com    Admin@12345     ADMIN
 *   manager@example.com  Manager@12345   MANAGER
 *   ali@example.com      password123     EMPLOYEE
 *
 * Public registration only creates employees (D1), so without this there would be no way to get
 * the first admin or manager (D2).
 *
 * @Profile("dev"): only runs on the dev profile, never on test or anywhere real.
 *                  These passwords are public (they are in this file), so they must stay dev-only.
 * CommandLineRunner: Spring calls run() once, right after the app has started.
 * Empty database only: if any user exists, nothing is added, so a restart never creates duplicates
 *                      and never touches your own data. Drop expense_dev to get the seed back.
 *
 * Passwords are hashed with the same BCrypt encoder as registration, so seeded users log in normally.
 * Sample expenses are added here in Step 3.1.
 */
@Slf4j
@Component
@Profile("dev")
@RequiredArgsConstructor
public class DataSeeder implements CommandLineRunner {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    @Override
    public void run(String... args) {
        if (userRepository.count() > 0) {
            log.info("Seed data skipped: the database already has users");
            return;
        }

        List<User> users = userRepository.saveAll(List.of(
                user("System Admin", "admin@example.com", "Admin@12345", Role.ADMIN),
                user("Sara Ahmed", "manager@example.com", "Manager@12345", Role.MANAGER),
                user("Ali Khan", "ali@example.com", "password123", Role.EMPLOYEE)));

        log.info("Seed data created: {} users", users.size()); // never the passwords
    }

    private User user(String name, String email, String rawPassword, Role role) {
        return new User(null, name, email, passwordEncoder.encode(rawPassword), role, true, Instant.now());
    }
}
