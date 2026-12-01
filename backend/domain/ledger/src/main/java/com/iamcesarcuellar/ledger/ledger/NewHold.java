package com.iamcesarcuellar.ledger.ledger;

import java.time.Duration;
import java.util.UUID;

/**
 * A hold about to be placed in one organization: {@code amount} in integers of the minor unit of
 * {@code currency}, which must be the account's, on a posting account that may not go negative. It lasts
 * {@code expiresIn} from the instant the ledger places it, or {@link Holds#DEFAULT_EXPIRY} when that is
 * empty. {@code createdBy} is who places it; {@code origin} is empty for holds placed by hand.
 */
public record NewHold(
        UUID organizationId,
        UUID accountId,
        long amount,
        String currency,
        Duration expiresIn,
        String description,
        UUID createdBy,
        Origin origin) {}
