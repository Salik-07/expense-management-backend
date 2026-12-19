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
 * An access token (JWT) that was logged out, as stored in MongoDB (collection "revoked_tokens", D16).
 *
 * A JWT can't be "switched off": it stays valid until its exp time. So at logout we write down
 * its unique id (jti), and JwtAuthenticationFilter refuses any token whose id is on this list.
 * Only the id is stored, never the token itself.
 */
@Document(collection = "revoked_tokens")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class RevokedToken {

    /** The token's jti, used as the document id: unique, and looked up by id on every request. */
    @Id
    private String jti;

    private String userId;

    /**
     * The token's own expiry time. TTL index: MongoDB deletes the document once this passes
     * (checked about once a minute). After that the token is refused anyway, because it expired.
     */
    @Indexed(expireAfter = "0s")
    private Instant expiresAt;
}
