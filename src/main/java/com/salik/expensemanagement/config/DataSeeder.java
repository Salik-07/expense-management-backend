package com.salik.expensemanagement.config;

import com.salik.expensemanagement.model.Expense;
import com.salik.expensemanagement.model.ExpenseCategory;
import com.salik.expensemanagement.model.ExpenseStatus;
import com.salik.expensemanagement.model.Role;
import com.salik.expensemanagement.model.User;
import com.salik.expensemanagement.repository.ExpenseRepository;
import com.salik.expensemanagement.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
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
 *
 * Sample expenses (Step 3.1): Ali gets 7 expenses, so every list and report has data right away:
 *   - 3 PENDING (the manager's queue), 2 APPROVED and 1 REJECTED (reviewed by Sara), 1 CANCELLED
 *   - every category, and one expense from last month (for the monthly report)
 * Dates are counted back from today, so they are never in the future and always look recent.
 */
@Slf4j
@Component
@Profile("dev")
@RequiredArgsConstructor
public class DataSeeder implements CommandLineRunner {

    private final UserRepository userRepository;
    private final ExpenseRepository expenseRepository;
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

        String saraId = users.get(1).getId(); // the manager reviews
        String aliId = users.get(2).getId();  // the employee submits
        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);

        List<Expense> expenses = expenseRepository.saveAll(List.of(
                expense("Mobile Data Package", "Monthly internet for remote work",
                        "1500.00", ExpenseCategory.OTHER, 1, aliId, now),
                expense("Client Meeting Travel", "Taxi fare for client meeting",
                        "2500.00", ExpenseCategory.TRAVEL, 2, aliId, now),
                expense("Team Lunch", null,
                        "1850.50", ExpenseCategory.FOOD, 5, aliId, now),
                approved(expense("Printer Ink and Paper", "Cartridges and 5 reams of A4 paper",
                        "6200.00", ExpenseCategory.OFFICE_SUPPLIES, 10, aliId, now), saraId),
                cancelled(expense("Taxi to Airport", "Trip was postponed",
                        "1200.00", ExpenseCategory.TRAVEL, 15, aliId, now)),
                rejected(expense("Spring Boot Online Course", "Udemy course for backend training",
                        "3999.99", ExpenseCategory.TRAINING, 20, aliId, now), saraId,
                        "Training must be approved by your manager before you buy it"),
                approved(expense("Hotel Stay - Lahore Conference", "Two nights at the conference hotel",
                        "24000.00", ExpenseCategory.ACCOMMODATION, 35, aliId, now), saraId)));

        log.info("Seed data created: {} users, {} expenses", users.size(), expenses.size()); // never the passwords
    }

    private User user(String name, String email, String rawPassword, Role role) {
        return new User(null, name, email, passwordEncoder.encode(rawPassword), role, true, Instant.now());
    }

    /** A PENDING expense spent daysAgo days ago and submitted 3 hours after the spending. */
    private static Expense expense(String title, String description, String amount, ExpenseCategory category,
                                   int daysAgo, String submittedBy, Instant now) {
        Expense expense = new Expense();
        expense.setTitle(title);
        expense.setDescription(description);
        expense.setAmount(new BigDecimal(amount));
        expense.setCategory(category);
        expense.setExpenseDate(now.minus(Duration.ofDays(daysAgo)));
        expense.setStatus(ExpenseStatus.PENDING);
        expense.setSubmittedBy(submittedBy);
        expense.setCreatedAt(expense.getExpenseDate().plus(Duration.ofHours(3)));
        return expense;
    }

    /** Approved by the reviewer one day after it was submitted. */
    private static Expense approved(Expense expense, String reviewerId) {
        expense.setStatus(ExpenseStatus.APPROVED);
        expense.setReviewedBy(reviewerId);
        expense.setReviewedAt(expense.getCreatedAt().plus(Duration.ofDays(1)));
        return expense;
    }

    /** Rejected by the reviewer one day after it was submitted, with a reason. */
    private static Expense rejected(Expense expense, String reviewerId, String reason) {
        expense.setStatus(ExpenseStatus.REJECTED);
        expense.setReviewedBy(reviewerId);
        expense.setReviewedAt(expense.getCreatedAt().plus(Duration.ofDays(1)));
        expense.setRejectionReason(reason);
        return expense;
    }

    /** Cancelled by its owner before anyone reviewed it. */
    private static Expense cancelled(Expense expense) {
        expense.setStatus(ExpenseStatus.CANCELLED);
        return expense;
    }
}
