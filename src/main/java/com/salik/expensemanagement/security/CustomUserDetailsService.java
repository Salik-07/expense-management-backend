package com.salik.expensemanagement.security;

import com.salik.expensemanagement.repository.UserRepository;
import com.salik.expensemanagement.service.UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

/**
 * Tells Spring Security how to find a user by "username" (for us, the email).
 *
 * Called by the AuthenticationManager during login, and from Step 2.4 by the JWT filter
 * on every request. It only loads the user; checking the password and the active flag is
 * done by Spring Security afterwards.
 */
@Service
@RequiredArgsConstructor
public class CustomUserDetailsService implements UserDetailsService {

    private final UserRepository userRepository;

    @Override
    public UserDetails loadUserByUsername(String email) throws UsernameNotFoundException {
        // Same normalization as registration, so "Ali@Example.com" finds "ali@example.com"
        return userRepository.findByEmail(UserService.normalizeEmail(email))
                // findByEmail returns an Optional<User>, a box that either holds the user or is empty.
                // .map(CustomUserDetails::new) builds a CustomUserDetails from the user if there is one,
                // and does nothing if the box is empty.
                // CustomUserDetails::new is short for user -> new CustomUserDetails(user).
                .map(CustomUserDetails::new)
                // Spring turns this into a plain "bad credentials" error, so a caller
                // can't tell "unknown email" from "wrong password" (D13)
                .orElseThrow(() -> new UsernameNotFoundException("User not found"));
    }
}
