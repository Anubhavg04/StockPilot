package com.stockpilot.app.auth.security;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** JWT signing/expiration configuration, bound from {@code stockpilot.security.jwt.*}. */
@Getter
@Setter
@ConfigurationProperties(prefix = "stockpilot.security.jwt")
public class JwtProperties {

    /** Base64-encoded HMAC signing secret (>= 256 bits). */
    private String secret;
    private long accessExpirationMs = 900_000;      // 15 minutes
    private long refreshExpirationMs = 604_800_000;  // 7 days
    private String issuer = "stockpilot";
}
