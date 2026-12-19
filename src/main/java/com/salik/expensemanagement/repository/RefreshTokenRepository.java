package com.salik.expensemanagement.repository;

import com.salik.expensemanagement.model.RefreshToken;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.Optional;

/**
 * Database access for refresh tokens.
 */
public interface RefreshTokenRepository extends MongoRepository<RefreshToken, String> {

    /** Finds a token by the hash of what the client sent (the raw token is never stored). */
    Optional<RefreshToken> findByTokenHash(String tokenHash);
}
