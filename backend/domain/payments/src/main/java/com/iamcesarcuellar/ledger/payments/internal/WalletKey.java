package com.iamcesarcuellar.ledger.payments.internal;

import com.iamcesarcuellar.ledger.payments.KeyStatus;
import com.iamcesarcuellar.ledger.payments.KeyType;
import java.time.Instant;
import java.util.UUID;

/** A payment key of a wallet, as the ledger keeps it. */
public record WalletKey(
        UUID id,
        UUID organizationId,
        UUID walletId,
        KeyType type,
        String value,
        KeyStatus status,
        String requestKey,
        Instant createdAt,
        UUID createdBy,
        Instant activatedAt,
        Instant cancelRequestedAt,
        UUID cancelledBy,
        Instant cancelledAt,
        Instant refusedAt,
        String refusal) {}
