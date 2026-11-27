package com.iamcesarcuellar.ledger.pricing;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import com.iamcesarcuellar.ledger.accounts.AccountPurpose;

/**
 * What a charge of a payment is, and the system account its money goes to: the fee to fee income (4100), the VAT on
 * the fee to VAT payable (2400), each withholding to withholdings payable (2500), one account for every tax (ADR 53).
 */
public enum ChargeConcept {
    FEE(AccountPurpose.FEE_INCOME),
    VAT(AccountPurpose.VAT_PAYABLE),
    WITHHOLDING(AccountPurpose.WITHHOLDINGS_PAYABLE);

    private final AccountPurpose account;

    ChargeConcept(AccountPurpose account) {
        this.account = account;
    }

    /** The purpose of the system account that the charge credits. */
    public AccountPurpose account() {
        return account;
    }

    @JsonValue
    public String code() {
        return Codes.of(this);
    }

    @JsonCreator
    public static ChargeConcept fromCode(String code) {
        return Codes.parse(ChargeConcept.class, code);
    }
}
