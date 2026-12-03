package com.iamcesarcuellar.ledger.pricing.web;

import com.iamcesarcuellar.ledger.identity.ActiveOrganization;
import com.iamcesarcuellar.ledger.identity.Permission;
import com.iamcesarcuellar.ledger.identity.RequiresPermission;
import com.iamcesarcuellar.ledger.pricing.internal.WithholdingSummaryService;
import com.iamcesarcuellar.ledger.pricing.web.PricingResponses.WithholdingSummaryResponse;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * A merchant's withholding summary for a taxable year, among the reports (ADR 114). Only merchants' wallets have one (422
 * wallet-not-a-merchant).
 */
@RestController
@RequestMapping("/api/v1/reports")
public class WithholdingSummaryController {

    private final WithholdingSummaryService summaries;

    public WithholdingSummaryController(WithholdingSummaryService summaries) {
        this.summaries = summaries;
    }

    /**
     * The merchant's withholding summary for a taxable year, in Colombia's time: the agent's and the merchant's details
     * and, per withholding rule and rate, the base and what was withheld, over the payments completed and not returned.
     * It carries no signature: issuing certificates is each organization's obligation. The merchant's document is whole
     * only to whoever also holds {@code personal.data.view}, and masked to everyone else (ADR 180).
     */
    @GetMapping("/withholding-summary")
    @RequiresPermission(Permission.PRICING_VIEW)
    public WithholdingSummaryResponse summary(
            ActiveOrganization active, @RequestParam UUID walletId, @RequestParam int year) {
        return WithholdingSummaryResponse.of(
                summaries.summary(active, walletId, year), active.can(Permission.PERSONAL_DATA_VIEW));
    }
}
