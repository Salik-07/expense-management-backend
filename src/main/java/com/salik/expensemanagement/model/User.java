package com.salik.expensemanagement.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

/**
 * A person who can log in. Stored in the "users" collection.
 * Never returned from the API directly: responses use a DTO without the password.
 */
@Document(collection = "users")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class User {

    @Id
    private String id;

    private String name;

    /** Stored trimmed and lower-cased. The unique index stops two accounts with the same email. */
    @Indexed(unique = true)
    private String email;

    /** BCrypt hash, never the plain password. @JsonIgnore keeps it out of JSON as a safety net. */
    @JsonIgnore
    private String password;

    private Role role;

    /** false = deactivated: the user can no longer log in, but their history is kept. */
    private boolean active;

    /** When the account was created, in UTC. */
    private Instant createdAt;
}
