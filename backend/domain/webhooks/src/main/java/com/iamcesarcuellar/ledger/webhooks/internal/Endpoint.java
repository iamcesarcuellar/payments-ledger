package com.iamcesarcuellar.ledger.webhooks.internal;

import com.iamcesarcuellar.ledger.webhooks.EndpointStatus;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * A webhook destination of an organization. {@code secret} signs its deliveries and is never shown after it was created
 * or rotated; {@code disabledReason} says who disabled it: {@code by_member} or {@code consecutive_failures}.
 */
public record Endpoint(
        UUID id,
        UUID organizationId,
        String url,
        String description,
        List<String> eventTypes,
        EndpointStatus status,
        String disabledReason,
        Instant statusChangedAt,
        UUID statusChangedBy,
        String secret,
        Instant secretRotatedAt,
        int consecutiveFailures,
        Instant createdAt,
        UUID createdBy) {}
