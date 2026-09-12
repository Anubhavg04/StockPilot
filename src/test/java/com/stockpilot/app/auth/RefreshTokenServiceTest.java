package com.stockpilot.app.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.stockpilot.app.auth.entity.RefreshToken;
import com.stockpilot.app.auth.service.RefreshTokenService;
import com.stockpilot.app.common.exception.UnauthorizedException;
import com.stockpilot.app.support.AbstractIntegrationTest;
import com.stockpilot.app.user.entity.Role;
import com.stockpilot.app.user.entity.User;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class RefreshTokenServiceTest extends AbstractIntegrationTest {

    @Autowired
    private RefreshTokenService refreshTokenService;

    @Test
    @DisplayName("rotating a token once then replaying old token triggers reuse detection and revokes newly-rotated token")
    void refreshTokenReuseDetectionRevokesAllSessions() {
        User user = createUser(Role.SALES_MANAGER);
        String oldRawToken = refreshTokenService.create(user);
        RefreshToken oldToken = refreshTokenService.verify(oldRawToken);

        String newlyRotatedRawToken = refreshTokenService.rotate(oldToken);
        assertThat(newlyRotatedRawToken).isNotEqualTo(oldRawToken);

        // Calling verify() on the old raw token must trigger reuse detection and revoke all sessions
        assertThatThrownBy(() -> refreshTokenService.verify(oldRawToken))
                .isInstanceOf(UnauthorizedException.class)
                .hasMessage("Refresh token reuse detected; all sessions revoked");

        // The newly-rotated (second-generation) token is now also invalid afterward
        assertThatThrownBy(() -> refreshTokenService.verify(newlyRotatedRawToken))
                .isInstanceOf(UnauthorizedException.class);
    }
}
