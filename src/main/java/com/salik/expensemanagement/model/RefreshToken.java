package com.salik.expensemanagement.model;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

/**
 * A refresh token, as stored in MongoDB (collection "refresh_tokens", D16).
 *
 * The client gets a long random string. We only store its SHA-256 hash, like a password:
 * someone who reads the database still can't use the tokens.
 *
 * Kept after use with revoked = true, so a stolen, already-used token is recognised and refused.
 */
@Document(collection = "refresh_tokens")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class RefreshToken {

    @Id
    private String id;

    /** SHA-256 of the token the client holds. Unique, and indexed because every refresh looks it up. */
    @Indexed(unique = true)
    private String tokenHash;

    @Indexed
    private String userId;

    /**
     * When the token stops working.
     *
     * @Indexed(expireAfter = "0s"): automatic clean-up
     *
     * A normal index only makes searching faster. This one is a TTL index ("time to live"),
     * which adds an auto-delete rule.
     *   - About once a minute, MongoDB looks at the expiresAt dates and deletes every document
     *     whose time has passed.
     *   - "0s" means "delete right at expiresAt", with no extra wait. "1h" would mean
     *     "delete one hour after expiresAt".
     *
     * Example: Ali logs in on 1 December at 10:00. His refresh token gets expiresAt = 8 December,
     * 10:00 (7 days). Around 8 December, 10:01, MongoDB deletes that document by itself.
     *
     * Without it, every login would leave a document behind forever.
     */
    @Indexed(expireAfter = "0s")
    private Instant expiresAt;

    /**
     * revoked: a "cancelled" stamp
     *
     * It starts as false, and becomes true in two situations:
     *   1. When the token is used to refresh. Ali sends refresh token A and gets a new pair with
     *      refresh token B. A is stamped revoked = true, so it can only be used once ("rotation").
     *   2. When the user logs out. The current refresh token is stamped revoked = true.
     *
     * Why stamp it instead of deleting it right away? Say a thief copied token A and tries it after
     * Ali has already used it:
     *   - With the stamp, we find A, see "already used", refuse with 401, and know it's a
     *     suspicious reuse.
     *   - If we'd deleted it, we'd only see "unknown token". It's still refused, but we can't tell
     *     that someone reused an old token.
     *
     * The stamped document doesn't stay forever: the TTL index on expiresAt deletes it once its
     * expiresAt passes.
     */
    private boolean revoked;

    private Instant createdAt;
}
