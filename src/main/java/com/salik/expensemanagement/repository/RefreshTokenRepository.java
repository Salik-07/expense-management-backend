package com.salik.expensemanagement.repository;

import com.salik.expensemanagement.model.RefreshToken;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.data.mongodb.repository.Query;
import org.springframework.data.mongodb.repository.Update;

import java.util.Optional;

/**
 * Database access for refresh tokens.
 */
public interface RefreshTokenRepository extends MongoRepository<RefreshToken, String> {

    /** Finds a token by the hash of what the client sent (the raw token is never stored). */
    Optional<RefreshToken> findByTokenHash(String tokenHash);

    /**
     * Stamps the token as used, but only if it isn't already: one atomic update in MongoDB.
     * Returns how many documents changed: 1 = we revoked it, 0 = it was already revoked.
     *
     * The two annotations below make one MongoDB command in two parts: which document to change,
     * and what to change in it.
     *
     * The @Query line (which document): find the token whose tokenHash equals ?0 AND whose revoked is
     * still false.
     * - ?0 is a placeholder for the method's first argument. Calling revokeIfActive("abc123...")
     *   turns ?0 into "abc123...".
     * - Both conditions must be true. A token that is already revoked does not match.
     *
     * The @Update line (what to change): in the matching document, set revoked to true.
     * - $set is MongoDB's "change this field" operator. All other fields stay the same.
     *
     * The return value (long): MongoDB replies with how many documents it changed.
     * - 1: it found the token while it was still active and stamped it. This request wins.
     * - 0: nothing matched. The token was already revoked (or doesn't exist), so this request loses.
     *
     * Why the filter and the update must be in one command: MongoDB does the "find with
     * revoked: false" and the "set revoked: true" as one step, and no other request can sneak in
     * between. So when two requests send it at the same moment, only the first one finds
     * revoked: false. The second one finds true and gets 0. As two separate steps in Java
     * (load, check, then save), both requests could read false before either one saves.
     * That's the gap this closes.
     *
     * In plain words: "Stamp this coupon as used, but only if nobody has stamped it yet, and
     * tell me whether I was the one who stamped it."
     */
    @Query("{ 'tokenHash': ?0, 'revoked': false }")
    @Update("{ '$set': { 'revoked': true } }")
    long revokeIfActive(String tokenHash);

    /**
     * Stamps every still-active refresh token of one user as revoked, in one command.
     * Used when an admin deactivates the user. Returns how many tokens were changed,
     * e.g. 2 if the user was logged in on a laptop and a phone.
     */
    @Query("{ 'userId': ?0, 'revoked': false }")
    @Update("{ '$set': { 'revoked': true } }")
    long revokeAllActiveByUserId(String userId);

    /** Deletes all of one user's refresh tokens (used, revoked or not), e.g. when the user is deleted. Returns how many. */
    long deleteByUserId(String userId);
}
