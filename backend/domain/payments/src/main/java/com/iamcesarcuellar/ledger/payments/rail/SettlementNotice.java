package com.iamcesarcuellar.ledger.payments.rail;

import java.util.UUID;

/** The rail's word on a transfer it delivered: settled or rejected, for one of the ledger's participants. */
public record SettlementNotice(UUID organizationId, String transactionId, RailAnswer answer) {
}
