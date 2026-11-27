package com.iamcesarcuellar.ledger.pricing;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

/**
 * The tax a withholding rule withholds on account of: the label it carries on the withholding summary. Which
 * withholdings apply to an organization, and at which rates, is the organization's own tax decision.
 */
public enum WithholdingTax {
    INCOME,
    VAT,
    ICA;

    @JsonValue
    public String code() {
        return Codes.of(this);
    }

    @JsonCreator
    public static WithholdingTax fromCode(String code) {
        return Codes.parse(WithholdingTax.class, code);
    }
}
