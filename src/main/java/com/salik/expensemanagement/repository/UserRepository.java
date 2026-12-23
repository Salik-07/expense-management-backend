package com.salik.expensemanagement.repository;

import com.salik.expensemanagement.model.Role;
import com.salik.expensemanagement.model.User;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.Optional;

/**
 * Reads and writes users in MongoDB.
 * Spring Data writes the code for us: save, findById, findAll, deleteById, count... come from
 * MongoRepository, and the methods below are generated from their names.
 * Only services use this; controllers never touch repositories.
 */
public interface UserRepository extends MongoRepository<User, String> {

    /** Login and lookups: find the user with this (lower-cased) email, if any.
     * Optional makes the code handle "not found" explicitly, instead of risking a null crash.
     */
    Optional<User> findByEmail(String email);

    /** Registration: is this email already taken? Cheaper than loading the whole user. */
    boolean existsByEmail(String email);

    /** Admin user list filtered by role, one page at a time (the Pageable carries page, size and sort). */
    Page<User> findByRole(Role role, Pageable pageable);

    /** How many active users have this role, e.g. countByRoleAndActiveTrue(ADMIN) = how many admins can still log in. */
    long countByRoleAndActiveTrue(Role role);
}
