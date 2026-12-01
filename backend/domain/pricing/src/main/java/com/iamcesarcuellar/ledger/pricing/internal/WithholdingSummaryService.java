package com.iamcesarcuellar.ledger.pricing.internal;

import com.iamcesarcuellar.ledger.accounts.AccountsProblems;
import com.iamcesarcuellar.ledger.accounts.HolderDocument;
import com.iamcesarcuellar.ledger.accounts.HolderKind;
import com.iamcesarcuellar.ledger.accounts.WalletDirectory;
import com.iamcesarcuellar.ledger.accounts.WalletSummary;
import com.iamcesarcuellar.ledger.common.problem.CommonProblems;
import com.iamcesarcuellar.ledger.identity.ActiveOrganization;
import com.iamcesarcuellar.ledger.identity.Permission;
import com.iamcesarcuellar.ledger.pricing.PricingProblems;
import com.iamcesarcuellar.ledger.pricing.internal.ChargeRepository.SummaryLine;
import com.iamcesarcuellar.ledger.pricing.internal.ChargeRepository.SummaryTotals;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The withholding summary of a merchant for a taxable year (ADR 56): the data that article 381 of the Estatuto
 * Tributario lists for a certificate of withholding on concepts other than employment, gathered from what the
 * merchant's payments were charged. It carries no signature and is not by itself a certificate with legal value;
 * issuing certificates is each organization's obligation. A payment counts in the year it was credited, in Colombia's
 * time, while it is completed and not returned.
 */
@Service
public class WithholdingSummaryService {

    /** Colombia's time: the year of a payment is that of the day it was credited there. */
    static final ZoneId COLOMBIA = ZoneId.of("America/Bogota");
    /** What the payments subject to withholding are, as a code the interfaces translate. */
    public static final String PAYMENT_CONCEPT = "incoming_instant_payments";

    /** A merchant's summary for one year. */
    public record WithholdingSummary(
            int year,
            WithholdingAgent agent,
            WalletSummary merchant,
            HolderDocument document,
            String currency,
            String paymentConcept,
            long payments,
            long totalBase,
            long totalWithheld,
            List<SummaryLine> lines,
            Instant generatedAt) {}

    private final PriceRepository prices;
    private final ChargeRepository charges;
    private final WalletDirectory wallets;
    private final Clock clock;

    public WithholdingSummaryService(
            PriceRepository prices, ChargeRepository charges, WalletDirectory wallets, Clock clock) {
        this.prices = prices;
        this.charges = charges;
        this.wallets = wallets;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public WithholdingSummary summary(ActiveOrganization active, UUID walletId, int year) {
        active.require(Permission.PRICING_VIEW);
        if (year < 2000 || year > 9999) {
            throw CommonProblems.invalidParameter("year", "A taxable year has four digits, from 2000.");
        }
        UUID organizationId = active.organizationId();
        WalletSummary merchant = wallets.find(organizationId, walletId).orElseThrow(AccountsProblems::walletNotFound);
        if (merchant.holderKind() != HolderKind.MERCHANT) {
            throw PricingProblems.walletNotAMerchant(walletId);
        }
        if (merchant.document() == null) {
            throw PricingProblems.merchantDocumentRequired(walletId);
        }
        Instant now = clock.instant();
        WithholdingAgent agent =
                prices.agentAt(organizationId, now).orElseThrow(PricingProblems::withholdingAgentRequired);
        Instant from = LocalDate.of(year, 1, 1).atStartOfDay(COLOMBIA).toInstant();
        Instant to = LocalDate.of(year + 1, 1, 1).atStartOfDay(COLOMBIA).toInstant();
        List<SummaryLine> lines = charges.summaryLines(organizationId, walletId, from, to);
        SummaryTotals totals = charges.summaryTotals(organizationId, walletId, from, to);
        long withheld = 0;
        for (SummaryLine line : lines) {
            withheld = Math.addExact(withheld, line.withheld());
        }
        return new WithholdingSummary(
                year,
                agent,
                merchant,
                merchant.document(),
                "COP",
                PAYMENT_CONCEPT,
                totals.payments(),
                totals.base(),
                withheld,
                lines,
                now);
    }
}
