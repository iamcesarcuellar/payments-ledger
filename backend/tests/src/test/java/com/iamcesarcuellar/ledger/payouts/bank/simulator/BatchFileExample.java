package com.iamcesarcuellar.ledger.payouts.bank.simulator;

import com.iamcesarcuellar.ledger.payouts.bank.PayoutBank;

/** The ledger's file of a batch (pain.001), written as the ledger writes it, for the check against the official schemas. */
public final class BatchFileExample {

    private BatchFileExample() {
    }

    public static byte[] write(PayoutBank.BatchToPay batch) {
        return BankFiles.batch(batch).content();
    }
}
