package com.aprovaflow.auth;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "auth_action_tokens")
public class AuthActionToken {

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Enumerated(EnumType.STRING)
    @Column(name = "action_type", nullable = false, length = 32, updatable = false)
    private AuthActionType actionType;

    @Column(name = "token_hash", nullable = false, length = 64, unique = true, updatable = false)
    private String tokenHash;

    @Column(name = "expires_at", nullable = false, updatable = false)
    private Instant expiresAt;

    @Column(name = "consumed_at")
    private Instant consumedAt;

    @Column(name = "revoked_at")
    private Instant revokedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected AuthActionToken() {
        // Exigido pelo JPA.
    }

    private AuthActionToken(
            UUID id,
            UUID userId,
            AuthActionType actionType,
            String tokenHash,
            Instant expiresAt,
            Instant createdAt) {
        this.id = Objects.requireNonNull(id, "id não pode ser nulo");
        this.userId = Objects.requireNonNull(userId, "userId não pode ser nulo");
        this.actionType = Objects.requireNonNull(actionType, "actionType não pode ser nulo");
        if (tokenHash == null || tokenHash.length() != 64) {
            throw new IllegalArgumentException("tokenHash deve ser SHA-256 em hexadecimal (64 caracteres).");
        }
        this.tokenHash = tokenHash;
        this.expiresAt = Objects.requireNonNull(expiresAt, "expiresAt não pode ser nulo");
        this.createdAt = Objects.requireNonNull(createdAt, "createdAt não pode ser nulo");
        if (!this.expiresAt.isAfter(this.createdAt)) {
            throw new IllegalArgumentException("expiresAt deve ser posterior a createdAt.");
        }
    }

    public static AuthActionToken issue(
            UUID userId,
            AuthActionType actionType,
            String tokenHash,
            Instant expiresAt,
            Instant createdAt) {
        return new AuthActionToken(
                UUID.randomUUID(),
                userId,
                actionType,
                tokenHash,
                expiresAt,
                createdAt);
    }

    public boolean isActiveAt(Instant now) {
        Objects.requireNonNull(now, "now não pode ser nulo");
        return consumedAt == null && revokedAt == null && expiresAt.isAfter(now);
    }

    public void consume(Instant now) {
        this.consumedAt = Objects.requireNonNull(now, "now não pode ser nulo");
    }

    public UUID getId() {
        return id;
    }

    public UUID getUserId() {
        return userId;
    }

    public AuthActionType getActionType() {
        return actionType;
    }

    public String getTokenHash() {
        return tokenHash;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public Instant getConsumedAt() {
        return consumedAt;
    }

    public Instant getRevokedAt() {
        return revokedAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    @Override
    public String toString() {
        return "AuthActionToken{id=" + id
                + ", userId=" + userId
                + ", actionType=" + actionType
                + ", expiresAt=" + expiresAt
                + ", consumedAt=" + consumedAt
                + ", revokedAt=" + revokedAt + '}';
    }
}
