package com.iamcesarcuellar.ledger.payments.rail;

/**
 * The return of a whole transfer: the return message's identifier (the same every time it is sent), the
 * return's own identifier, the transfer being returned, its amount in minor units of COP and why.
 */
public record ReturnOrder(
        String messageId,
        String returnId,
        String transactionId,
        String transferMessageId,
        String endToEndId,
        long amount,
        String currency,
        String reason) {}
