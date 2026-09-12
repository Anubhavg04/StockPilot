package com.stockpilot.app.user.dto;

import com.stockpilot.app.user.entity.Role;
import jakarta.validation.constraints.Size;

/** Admin PATCH request. Null fields are left unchanged. */
public record UpdateUserRequest(
        @Size(max = 120) String fullName,
        Role role,
        Boolean active) {
}
