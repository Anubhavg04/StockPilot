package com.stockpilot.app.auth.dto;

import com.stockpilot.app.user.entity.Role;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Self-service registration. {@code role} is optional and may not be ADMIN
 * (privileged roles are provisioned by an administrator); defaults to
 * SALES_MANAGER when omitted.
 */
public record RegisterRequest(
        @NotBlank @Size(max = 120) String fullName,
        @NotBlank @Email @Size(max = 180) String email,
        @NotBlank @Size(min = 8, max = 100) String password,
        Role role) {
}
