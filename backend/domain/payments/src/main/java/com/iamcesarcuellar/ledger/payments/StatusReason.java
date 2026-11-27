package com.iamcesarcuellar.ledger.payments;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

/**
 * Why the ledger or the rail refused a payment or a return: codes of ISO 20022's external code list
 * ExternalStatusReason1Code, used with these meanings.
 */
public enum StatusReason {
    /** InvalidCreditorAccountNumber: the key is not a wallet of the participant. */
    AC03,
    /** ClosedAccountNumber: the wallet is closed. */
    AC04,
    /** NotAllowedAmount: over the limit of an instant payment, or not positive. */
    AM02,
    /** NotAllowedCurrency: not COP. */
    AM03,
    /** Duplication: an identifier already used with other content. */
    AM05,
    /** TimeoutCreditorAgent: the receiving participant did not answer in time. */
    AB05,
    /** TimeoutInstructedAgent: the rail did not finish in time. */
    AB06,
    /** NotSpecifiedReasonAgentGenerated: any other reason. */
    MS03;

    @JsonValue
    public String code() {
        return name();
    }

    @JsonCreator
    public static StatusReason fromCode(String code) {
        return valueOf(code);
    }

    /** The reason a code names, or MS03 for a code outside this list. */
    public static StatusReason fromCodeOrOther(String code) {
        for (StatusReason reason : values()) {
            if (reason.name().equals(code)) {
                return reason;
            }
        }
        return MS03;
    }
}
