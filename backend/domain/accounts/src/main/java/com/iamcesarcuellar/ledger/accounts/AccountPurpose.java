package com.iamcesarcuellar.ledger.accounts;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

/**
 * The stable identifier of a system account. Other modules find the accounts they post to by purpose
 * and currency through {@link SystemAccounts}, never by code or name.
 */
public enum AccountPurpose {
    /** Class 1: what the organization owns or is owed. */
    ASSETS,
    /** Money in transit through the instant-payment rail until it settles (hot: no balance constraint). */
    RAIL_CLEARING,
    /** The bank account that bank-batch payouts are paid from, one per currency. */
    PAYOUT_BANK,
    /** Class 2: what the organization owes. */
    LIABILITIES,
    /** Group of the wallet accounts of customers. */
    CUSTOMER_WALLETS,
    /** Group of the wallet accounts of merchants. */
    MERCHANT_WALLETS,
    /** Payouts that left their wallet and that the bank has not paid or rejected yet. */
    PAYOUTS_IN_TRANSIT,
    /** VAT charged on fees and owed to the tax authority. */
    VAT_PAYABLE,
    /** Taxes withheld and owed to the tax authority. */
    WITHHOLDINGS_PAYABLE,
    /** Incoming payments the rail settled for a wallet that no longer took them: owed back to the payer. */
    INCOMING_PAYMENTS_TO_RETURN,
    /** Payouts the bank rejected or returned after their wallet was closed: owed back to the wallet's holder. */
    PAYOUTS_TO_RETURN,
    /**
     * Money the rail's settlement file says the organization holds and the ledger has not identified: someone's money,
     * owed until it is identified, never income (ADR 94).
     */
    UNIDENTIFIED_RAIL_FUNDS,
    /** Class 3: the owners' stake. */
    EQUITY,
    /** Capital contributed by the owners. */
    CAPITAL,
    /** Class 4: what the organization earns. */
    INCOME,
    /** The fee merchants are charged on incoming payments. A fee on payouts is on the roadmap: nothing charges one yet. */
    FEE_INCOME,
    /** Class 5: what the organization spends. */
    EXPENSES,
    /** What the instant-payment rail charges. On the roadmap: nothing posts to it yet. */
    RAIL_COSTS,
    /** What the bank charges for batches. On the roadmap: nothing posts to it yet. */
    BANK_COSTS,
    /** Adjusting entries that settle the differences found by reconciliation. */
    RECONCILIATION_ADJUSTMENTS;

    @JsonValue
    public String code() {
        return Codes.of(this);
    }

    @JsonCreator
    public static AccountPurpose fromCode(String code) {
        return Codes.parse(AccountPurpose.class, code);
    }
}
