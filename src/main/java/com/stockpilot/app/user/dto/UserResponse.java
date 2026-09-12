package com.stockpilot.app.user.dto;

import com.stockpilot.app.user.entity.Role;
import com.stockpilot.app.user.entity.User;
import java.time.Instant;

/** Public representation of a user. Never includes the password hash. */
public record UserResponse(
        Long id,
        String fullName,
        String email,
        Role role,
        boolean active,
        Instant createdAt,
        Instant updatedAt) {

    public static UserResponse from(User user) {
        return new UserResponse(
                user.getId(),
                user.getFullName(),
                user.getEmail(),
                user.getRole(),
                user.isActive(),
                user.getCreatedAt(),
                user.getUpdatedAt());
    }
}
