package com.stockpilot.app.auth.service;

import com.stockpilot.app.auth.dto.AuthResponse;
import com.stockpilot.app.auth.dto.LoginRequest;
import com.stockpilot.app.auth.dto.RegisterRequest;
import com.stockpilot.app.auth.entity.RefreshToken;
import com.stockpilot.app.auth.security.JwtService;
import com.stockpilot.app.auth.security.SecurityUtils;
import com.stockpilot.app.common.exception.ForbiddenException;
import com.stockpilot.app.common.exception.UnauthorizedException;
import com.stockpilot.app.user.dto.UserResponse;
import com.stockpilot.app.user.entity.Role;
import com.stockpilot.app.user.entity.User;
import com.stockpilot.app.user.service.UserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.AuthenticationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Authentication workflows: registration, login, token refresh (with rotation),
 * logout and current-user lookup. Passwords and tokens are never logged.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuthService {

    private final AuthenticationManager authenticationManager;
    private final UserService userService;
    private final JwtService jwtService;
    private final RefreshTokenService refreshTokenService;

    @Transactional
    public AuthResponse register(RegisterRequest request) {
        Role role = request.role() == null ? Role.SALES_MANAGER : request.role();
        if (role == Role.ADMIN) {
            throw new ForbiddenException("ADMIN accounts cannot be self-registered");
        }
        User user = userService.create(request.fullName(), request.email(), request.password(), role);
        log.info("Registered user {} with role {}", user.getEmail(), role);
        return issueTokens(user);
    }

    @Transactional
    public AuthResponse login(LoginRequest request) {
        try {
            authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(request.email(), request.password()));
        } catch (DisabledException ex) {
            log.warn("Login blocked for disabled account: {}", request.email());
            throw new UnauthorizedException("Account is disabled");
        } catch (BadCredentialsException ex) {
            log.warn("Failed login attempt for {}", request.email());
            throw new UnauthorizedException("Invalid email or password");
        } catch (AuthenticationException ex) {
            log.warn("Authentication failure for {}: {}", request.email(), ex.getClass().getSimpleName());
            throw new UnauthorizedException("Invalid email or password");
        }
        User user = userService.getByEmail(request.email());
        log.info("User {} logged in", user.getEmail());
        return issueTokens(user);
    }

    @Transactional
    public AuthResponse refresh(String rawRefreshToken) {
        RefreshToken current = refreshTokenService.verify(rawRefreshToken);
        User user = current.getUser();
        String rotatedRefreshToken = refreshTokenService.rotate(current);
        String accessToken = jwtService.generateAccessToken(user);
        return AuthResponse.of(accessToken, rotatedRefreshToken,
                jwtService.getAccessExpirationMs(), UserResponse.from(user));
    }

    @Transactional
    public void logout(String rawRefreshToken) {
        refreshTokenService.revoke(rawRefreshToken);
        log.info("Refresh token revoked on logout");
    }

    @Transactional(readOnly = true)
    public UserResponse getCurrentUser() {
        return UserResponse.from(userService.getById(SecurityUtils.getCurrentUserId()));
    }

    private AuthResponse issueTokens(User user) {
        String accessToken = jwtService.generateAccessToken(user);
        String refreshToken = refreshTokenService.create(user);
        return AuthResponse.of(accessToken, refreshToken,
                jwtService.getAccessExpirationMs(), UserResponse.from(user));
    }
}
