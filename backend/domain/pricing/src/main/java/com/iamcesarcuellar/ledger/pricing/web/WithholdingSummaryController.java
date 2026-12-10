package com.iamcesarcuellar.ledger.pricing.web;

import com.iamcesarcuellar.ledger.common.problem.ApiProblems;
import com.iamcesarcuellar.ledger.identity.ActiveOrganization;
import com.iamcesarcuellar.ledger.identity.Permission;
import com.iamcesarcuellar.ledger.identity.RequiresPermission;
import com.iamcesarcuellar.ledger.pricing.internal.WithholdingSummaryService;
import com.iamcesarcuellar.ledger.pricing.web.PricingResponses.WithholdingSummaryResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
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
    @Operation(
            summary = "Reads a merchant's withholding summary for a year",
            description = "Gathers, for one merchant's wallet and one year, the organization's details as withholding "
                    + "agent in force now, the merchant's details and, per withholding rule and rate, the base and "
                    + "what was withheld from the merchant's payments. A payment counts in the year it was credited, "
                    + "in the America/Bogota time zone, unless a return undid its charges. The merchant's document is "
                    + "masked unless the caller also holds `personal.data.view`. The summary carries no signature and "
                    + "is not a certificate.")
    @ApiProblems({
        "wallet-not-found",
        "wallet-not-a-merchant",
        "merchant-document-required",
        "withholding-agent-required"
    })
    @GetMapping("/withholding-summary")
    @RequiresPermission(Permission.PRICING_VIEW)
    public WithholdingSummaryResponse summary(
            ActiveOrganization active,
            @Parameter(description = "The identifier of the merchant's wallet.") @RequestParam UUID walletId,
            @Parameter(
                            description = "The year, from 2000 to 9999. It runs from January 1 to December 31 in the "
                                    + "America/Bogota time zone.",
                            schema = @Schema(type = "integer", format = "int32", minimum = "2000", maximum = "9999"))
                    @RequestParam
                    int year) {
        return WithholdingSummaryResponse.of(
                summaries.summary(active, walletId, year), active.can(Permission.PERSONAL_DATA_VIEW));
    }
}
