package com.apartmentledger.config.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.UUID;

@Service
public class JwtService {

    private final SecretKey signingKey;
    private final long accessExpiryMs;
    private final long refreshExpiryMs;

    public JwtService(
            @Value("${app.jwt.secret}") String secret,
            @Value("${app.jwt.access-expiry-ms}") long accessExpiryMs,
            @Value("${app.jwt.refresh-expiry-ms}") long refreshExpiryMs
    ) {
        this.signingKey = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.accessExpiryMs = accessExpiryMs;
        this.refreshExpiryMs = refreshExpiryMs;
    }

    /**
     * Generate an access JWT (15 min default).
     */
    public String generateAccessToken(UUID userId, UUID societyId, String role, String userType) {
        return buildToken(userId, societyId, role, userType, accessExpiryMs);
    }

    /**
     * Generate a refresh JWT (7 days default).
     */
    public String generateRefreshToken(UUID userId, UUID societyId, String role, String userType) {
        return buildToken(userId, societyId, role, userType, refreshExpiryMs);
    }

    /**
     * Parse and validate a JWT. Returns claims if valid.
     * Throws JwtException subclasses on failure.
     */
    public Claims parseToken(String token) {
        return Jwts.parser()
                .verifyWith(signingKey)
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }

    /**
     * Extract the custom principal from JWT claims.
     */
    public ApartmentLedgerPrincipal extractPrincipal(Claims claims) {
        return new ApartmentLedgerPrincipal(
                UUID.fromString(claims.getSubject()),
                UUID.fromString(claims.get("societyId", String.class)),
                claims.get("role", String.class),
                claims.get("userType", String.class)
        );
    }

    private String buildToken(UUID userId, UUID societyId, String role, String userType, long expiryMs) {
        Date now = new Date();
        return Jwts.builder()
                .subject(userId.toString())
                .claim("societyId", societyId.toString())
                .claim("role", role)
                .claim("userType", userType)
                .issuedAt(now)
                .expiration(new Date(now.getTime() + expiryMs))
                .signWith(signingKey)
                .compact();
    }
}
