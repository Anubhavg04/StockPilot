package com.stockpilot.app.auth.security;

import com.stockpilot.app.common.exception.UnauthorizedException;
import java.util.Optional;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/** Convenience accessors for the currently authenticated principal. */
public final class SecurityUtils {

    private SecurityUtils() {
    }

    public static Optional<CustomUserDetails> getCurrentUser() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof CustomUserDetails principal) {
            return Optional.of(principal);
        }
        return Optional.empty();
    }

    public static CustomUserDetails requireCurrentUser() {
        return getCurrentUser()
                .orElseThrow(() -> new UnauthorizedException("No authenticated user in security context"));
    }

    public static Long getCurrentUserId() {
        return requireCurrentUser().getId();
    }

    public static String getCurrentUserEmail() {
        return requireCurrentUser().getUsername();
    }
}
