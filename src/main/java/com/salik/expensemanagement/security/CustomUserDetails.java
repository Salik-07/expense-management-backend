package com.salik.expensemanagement.security;

import com.salik.expensemanagement.model.Role;
import com.salik.expensemanagement.model.User;
import lombok.Getter;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.util.Collection;
import java.util.List;

/**
 * Our user, in the shape Spring Security understands (the UserDetails interface).
 *
 * Spring Security doesn't know our User document. During login it asks for a UserDetails and reads:
 *   - getUsername()    → who it is (for us, the email)
 *   - getPassword()    → the BCrypt hash to check the typed password against
 *   - getAuthorities() → what the user may do: "ROLE_EMPLOYEE", "ROLE_MANAGER" or "ROLE_ADMIN"
 *   - isEnabled()      → false for a deactivated user (D14), so login is refused
 *
 * It also carries the id and role, so after login we can put them into the JWT without
 * loading the user from MongoDB again.
 */
@Getter
public class CustomUserDetails implements UserDetails {

    private final String id;
    private final String email;
    private final String password; // the hash, never the plain password
    private final Role role;
    private final boolean active;

    public CustomUserDetails(User user) {
        this.id = user.getId();
        this.email = user.getEmail();
        this.password = user.getPassword();
        this.role = user.getRole();
        this.active = user.isActive();
    }

    @Override
    public String getUsername() {
        return email;
    }

    /** The "ROLE_" prefix is Spring's convention: hasRole("ADMIN") later checks for "ROLE_ADMIN". */
    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return List.of(new SimpleGrantedAuthority("ROLE_" + role.name()));
    }

    @Override
    public boolean isEnabled() {
        return active;
    }

    /** Keeps the password hash out of logs. */
    @Override
    public String toString() {
        return "CustomUserDetails[id=" + id + ", role=" + role + ", active=" + active + "]";
    }
}
