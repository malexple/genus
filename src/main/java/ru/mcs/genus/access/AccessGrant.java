package ru.mcs.genus.access;

import java.time.OffsetDateTime;
import java.util.UUID;

public record AccessGrant(UUID grantId, int orgId, UUID granteeUserId, UUID rootPersonGuid,
                          GrantScope scope, GrantStatus status, UUID addressedUserId,
                          UUID decidedBy, String reason, OffsetDateTime expiresAt) {
}
