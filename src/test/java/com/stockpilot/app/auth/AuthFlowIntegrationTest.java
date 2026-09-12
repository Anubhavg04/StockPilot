package com.stockpilot.app.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.stockpilot.app.auth.dto.AuthResponse;
import com.stockpilot.app.auth.dto.LoginRequest;
import com.stockpilot.app.auth.dto.RefreshTokenRequest;
import com.stockpilot.app.auth.dto.RegisterRequest;
import com.stockpilot.app.support.AbstractIntegrationTest;
import com.stockpilot.app.user.entity.Role;
import com.stockpilot.app.user.entity.User;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

/**
 * End-to-end authentication behaviour over the real security filter chain:
 * registration, login, refresh-token rotation, logout, and the failure modes
 * that matter (bad credentials, disabled accounts, privilege escalation via
 * self-registration, and hash leakage).
 */
class AuthFlowIntegrationTest extends AbstractIntegrationTest {

    private static final String PASSWORD = "Passw0rd!";

    private RegisterRequest registration(String email, Role role) {
        return new RegisterRequest("Ada Lovelace", email, PASSWORD, role);
    }

    private String uniqueEmail() {
        return "auth%d@stockpilot.test".formatted(nextSequence());
    }

    private AuthResponse register(String email, Role role) throws Exception {
        String body = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(registration(email, role))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readValue(body, AuthResponse.class);
    }

    @Test
    @DisplayName("register issues tokens, defaults to SALES_MANAGER, and never returns the password hash")
    void registerIssuesTokens() throws Exception {
        String email = uniqueEmail();

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new RegisterRequest("Ada Lovelace", email, PASSWORD, null))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.refreshToken").isNotEmpty())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.user.email").value(email))
                .andExpect(jsonPath("$.user.role").value("SALES_MANAGER"))
                .andExpect(jsonPath("$.user.active").value(true))
                .andExpect(jsonPath("$.user.passwordHash").doesNotExist())
                .andExpect(content().string(not(org.hamcrest.Matchers.containsString("passwordHash"))));

        // Stored, not echoed: the persisted hash must differ from the raw password.
        User stored = userRepository.findByEmailIgnoreCase(email).orElseThrow();
        assertThat(stored.getPasswordHash()).isNotEqualTo(PASSWORD).startsWith("$2");
    }

    @Test
    @DisplayName("login with correct credentials returns tokens usable on /api/auth/me")
    void loginThenMe() throws Exception {
        String email = uniqueEmail();
        register(email, Role.SALES_MANAGER);

        String body = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new LoginRequest(email, PASSWORD))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        AuthResponse login = objectMapper.readValue(body, AuthResponse.class);

        mockMvc.perform(get("/api/auth/me").header("Authorization", bearer(login.accessToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.role").value("SALES_MANAGER"))
                .andExpect(jsonPath("$.passwordHash").doesNotExist());
    }

    @Test
    @DisplayName("refresh rotates the refresh token and the presented one stops working")
    void refreshRotatesToken() throws Exception {
        AuthResponse initial = register(uniqueEmail(), Role.SALES_MANAGER);

        String rotatedBody = mockMvc.perform(post("/api/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new RefreshTokenRequest(initial.refreshToken()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andReturn().getResponse().getContentAsString();
        AuthResponse rotated = objectMapper.readValue(rotatedBody, AuthResponse.class);

        assertThat(rotated.refreshToken()).isNotEqualTo(initial.refreshToken());

        // Replaying the consumed token triggers reuse detection and revokes all sessions.
        mockMvc.perform(post("/api/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new RefreshTokenRequest(initial.refreshToken()))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.message").value("Refresh token reuse detected; all sessions revoked"));

        // Because reuse was detected, the rotated token is now also revoked.
        mockMvc.perform(post("/api/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new RefreshTokenRequest(rotated.refreshToken()))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    @DisplayName("logout revokes the refresh token")
    void logoutRevokesRefreshToken() throws Exception {
        AuthResponse auth = register(uniqueEmail(), Role.SALES_MANAGER);

        // Logout is an authenticated route: you revoke your own session, so the
        // access token must accompany the refresh token being surrendered.
        mockMvc.perform(post("/api/auth/logout")
                        .header("Authorization", bearer(auth.accessToken()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new RefreshTokenRequest(auth.refreshToken()))))
                .andExpect(status().isNoContent());

        mockMvc.perform(post("/api/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new RefreshTokenRequest(auth.refreshToken()))))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("unknown refresh token is rejected")
    void unknownRefreshTokenRejected() throws Exception {
        mockMvc.perform(post("/api/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new RefreshTokenRequest("not-a-real-refresh-token"))))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("login with the wrong password returns 401 without revealing which field was wrong")
    void loginWithWrongPassword() throws Exception {
        String email = uniqueEmail();
        register(email, Role.SALES_MANAGER);

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new LoginRequest(email, "WrongPassword1!"))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Invalid email or password"));
    }

    @Test
    @DisplayName("login for an unknown email returns the same 401 message")
    void loginWithUnknownEmail() throws Exception {
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new LoginRequest("nobody@stockpilot.test", PASSWORD))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Invalid email or password"));
    }

    @Test
    @DisplayName("a disabled account cannot log in")
    void disabledAccountCannotLogin() throws Exception {
        String email = uniqueEmail();
        register(email, Role.SALES_MANAGER);
        User user = userRepository.findByEmailIgnoreCase(email).orElseThrow();
        userService.setActive(user.getId(), false);

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new LoginRequest(email, PASSWORD))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Account is disabled"));
    }

    @Test
    @DisplayName("registering an email that already exists returns 409 DUPLICATE_RESOURCE")
    void duplicateEmailRejected() throws Exception {
        String email = uniqueEmail();
        register(email, Role.SALES_MANAGER);

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(registration(email, Role.SALES_MANAGER))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE_RESOURCE"));
    }

    @Test
    @DisplayName("ADMIN accounts cannot be self-registered")
    void adminSelfRegistrationForbidden() throws Exception {
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(registration(uniqueEmail(), Role.ADMIN))))
                .andExpect(status().isForbidden());

        assertThat(userRepository.count()).isZero();
    }

    @Test
    @DisplayName("invalid registration payloads return 400 with per-field errors")
    void registrationValidation() throws Exception {
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new RegisterRequest("", "not-an-email", "short", null))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors", hasSize(3)));

        assertThat(userRepository.count()).isZero();
    }

    @Test
    @DisplayName("a protected endpoint without a token returns 401 UNAUTHORIZED")
    void protectedEndpointRequiresToken() throws Exception {
        mockMvc.perform(get("/api/auth/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));

        mockMvc.perform(get("/api/products"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("a tampered or malformed access token is rejected")
    void tamperedTokenRejected() throws Exception {
        String token = tokenFor(Role.SALES_MANAGER);
        String tampered = token.substring(0, token.length() - 4) + "AAAA";

        mockMvc.perform(get("/api/auth/me").header("Authorization", bearer(tampered)))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/auth/me").header("Authorization", bearer("garbage.token.value")))
                .andExpect(status().isUnauthorized());
    }
}
