package com.salik.expensemanagement.repository;

import com.salik.expensemanagement.model.RevokedToken;
import org.springframework.data.mongodb.repository.MongoRepository;

/**
 * Database access for logged-out access tokens. The id is the token's jti,
 * so the built-in save() and existsById() are all we need.
 */
public interface RevokedTokenRepository extends MongoRepository<RevokedToken, String> {
}
