package com.aistudy.assistant.identity.event;

import java.util.List;

/**
 * Domain event emitted when one or more users are created, have their administrative class updated,
 * or have their account status changed so administrative-class chat memberships stay synchronized.
 */
public record UserAdministrativeClassSyncEvent(
        List<Long> userIds
) {
    public static UserAdministrativeClassSyncEvent ofUser(Long userId) {
        return new UserAdministrativeClassSyncEvent(userId != null ? List.of(userId) : List.of());
    }
}
