package com.iamcesarcuellar.ledger.tests.guarantees;

import java.util.ArrayList;
import java.util.List;

/** Every case of the guarantees, schema by schema (ADR 128). A new schema's cases are added here. */
final class AllCases {

    private AllCases() {
    }

    static List<Case> all() {
        List<Case> cases = new ArrayList<>();
        cases.addAll(IdentityCases.cases());
        cases.addAll(AccountsCases.cases());
        cases.addAll(LedgerCases.cases());
        cases.addAll(CommonCases.cases());
        cases.addAll(PaymentsCases.cases());
        cases.addAll(PricingCases.cases());
        cases.addAll(PayoutsCases.cases());
        cases.addAll(WebhooksCases.cases());
        cases.addAll(ReconciliationCases.cases());
        cases.addAll(RailCases.cases());
        cases.addAll(BankCases.cases());
        cases.addAll(ReceiverCases.cases());
        return cases;
    }
}
