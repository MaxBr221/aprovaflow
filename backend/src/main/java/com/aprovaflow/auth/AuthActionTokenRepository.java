package com.aprovaflow.auth;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AuthActionTokenRepository extends JpaRepository<AuthActionToken, UUID> {

    Optional<AuthActionToken> findByTokenHashAndActionType(
            String tokenHash, AuthActionType actionType);

    @Modifying
    @Query("""
            UPDATE AuthActionToken t
               SET t.revokedAt = :now
             WHERE t.userId = :userId
               AND t.actionType = :actionType
               AND t.consumedAt IS NULL
               AND t.revokedAt IS NULL
            """)
    int revokePendingByUserAndType(
            @Param("userId") UUID userId,
            @Param("actionType") AuthActionType actionType,
            @Param("now") Instant now);
}
