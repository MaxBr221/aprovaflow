package com.aprovaflow.auth;

import com.aprovaflow.common.exception.ResourceNotFoundException;
import java.util.Optional;
import java.util.UUID;

/**
 * Guardião de propriedade e anti-enumeração por Estudante (ADR-0002).
 * Recursos pertencentes a outro Estudante retornam sempre 404 Not Found (nunca 403 Forbidden).
 */
public final class UserOwnedResources {

    private UserOwnedResources() {}

    public static <T> T requireOwned(Optional<T> scopedCandidate, String notFoundMessage) {
        return scopedCandidate.orElseThrow(() -> new ResourceNotFoundException(notFoundMessage));
    }

    public static void requireOwnership(UUID resourceOwnerId, UUID currentUserId, String notFoundMessage) {
        if (resourceOwnerId == null || currentUserId == null || !resourceOwnerId.equals(currentUserId)) {
            throw new ResourceNotFoundException(notFoundMessage);
        }
    }
}
