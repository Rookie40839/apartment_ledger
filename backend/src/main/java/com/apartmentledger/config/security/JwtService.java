package com.apartmentledger.config.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.List;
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
    public String generateAccessToken(UUID userId, UUID societyId, List<String> roles,
                                       String userType, UUID flatId) {
        return buildToken(userId, societyId, roles, userType, flatId, accessExpiryMs);
    }

    /**
     * Generate a refresh JWT (7 days default).
     */
    public String generateRefreshToken(UUID userId, UUID societyId, List<String> roles,
                                        String userType, UUID flatId) {
        return buildToken(userId, societyId, roles, userType, flatId, refreshExpiryMs);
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
     * Handles both legacy single-string "role" and new array "roles" claim.
     */
    @SuppressWarnings("unchecked")
    public ApartmentLedgerPrincipal extractPrincipal(Claims claims) {
        // Parse roles: support both new "roles" (array) and legacy "role" (string)
        List<String> roles;
        Object rolesObj = claims.get("roles");
        if (rolesObj instanceof List<?>) {
            roles = (List<String>) rolesObj;
        } else {
            // Fallback for tokens issued before the migration
            String singleRole = claims.get("role", String.class);
            roles = singleRole != null ? List.of(singleRole) : List.of();
        }

        // Parse society_id (support both new "society_id" and legacy "societyId")
        String societyIdStr = claims.get("society_id", String.class);
        if (societyIdStr == null) {
            societyIdStr = claims.get("societyId", String.class);
        }

        // Parse flat_id (nullable)
        String flatIdStr = claims.get("flat_id", String.class);

        return new ApartmentLedgerPrincipal(
                UUID.fromString(claims.getSubject()),
                societyIdStr != null ? UUID.fromString(societyIdStr) : null,
                roles,
                claims.get("userType", String.class),
                flatIdStr != null ? UUID.fromString(flatIdStr) : null
        );
    }

    private String buildToken(UUID userId, UUID societyId, List<String> roles,
                              String userType, UUID flatId, long expiryMs) {
        Date now = new Date();
        var builder = Jwts.builder()
                .id(UUID.randomUUID().toString())
                .subject(userId.toString())
                .claim("society_id", societyId.toString())
                .claim("roles", roles)
                .claim("userType", userType)
                .issuedAt(now)
                .expiration(new Date(now.getTime() + expiryMs));

        if (flatId != null) {
            builder.claim("flat_id", flatId.toString());
        }

        return builder.signWith(signingKey).compact();
    }
}
