package com.salik.expensemanagement.mapper;

import com.salik.expensemanagement.dto.response.UserResponse;
import com.salik.expensemanagement.model.User;
import org.springframework.stereotype.Component;

/**
 * Converts the User document (what MongoDB stores) into a UserResponse (what the API returns).
 * Only safe fields are copied; the password hash stays behind.
 *
 * A Spring bean (@Component), so services receive it through their constructor like any other dependency.
 */
@Component
public class UserMapper {

    public UserResponse toResponse(User user) {
        return new UserResponse(
                user.getId(),
                user.getName(),
                user.getEmail(),
                user.getRole(),
                user.isActive(),
                user.getCreatedAt());
    }
}
