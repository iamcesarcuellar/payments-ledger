package com.iamcesarcuellar.ledger.api.dashboard;

import com.iamcesarcuellar.ledger.common.ids.ActorKind;
import com.iamcesarcuellar.ledger.common.ids.Actors;
import com.iamcesarcuellar.ledger.common.invariants.InvariantResult;
import com.iamcesarcuellar.ledger.common.invariants.InvariantStatus;
import com.iamcesarcuellar.ledger.common.invariants.InvariantStore;
import com.iamcesarcuellar.ledger.identity.ActiveOrganization;
import com.iamcesarcuellar.ledger.identity.Permission;
import com.iamcesarcuellar.ledger.identity.RequiresPermission;
import com.iamcesarcuellar.ledger.identity.TokenCreators;
import com.iamcesarcuellar.ledger.identity.TokenExpiries;
import com.iamcesarcuellar.ledger.ledger.Seals;
import com.iamcesarcuellar.ledger.payouts.PayoutAttention;
import com.iamcesarcuellar.ledger.reconciliation.ReconciliationAttention;
import com.iamcesarcuellar.ledger.webhooks.WebhookAttention;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * What asks for attention in the active organization (ADR 117), for the dashboard, each item from the module it is about,
 * through that module's public interface: open reconciliation differences; adjustments waiting for a decision and how many
 * of them whoever reads may approve; payouts in transit for longer than one bank close; webhook destinations disabled and
 * deliveries failed; invariants that fail; entries waiting for a seal for longer than its margin; and API tokens about to
 * expire. An item is there only for whoever may see what it is about (its module's permission); what the role cannot see
 * is neither read nor sent.
 */
@RestController
@RequestMapping("/api/v1/attention")
public class AttentionController {

    /**
     * One item: what it is about ({@code kind}), how many, the oldest or soonest instant when it has one, and, for
     * adjustments, how many whoever reads may approve.
     */
    public record ItemResponse(String kind, long count, Instant since, Long canApprove) {}

    public record AttentionResponse(UUID organizationId, Instant asOf, List<ItemResponse> items) {}

    private final ReconciliationAttention reconciliation;
    private final PayoutAttention payouts;
    private final WebhookAttention webhooks;
    private final InvariantStore invariants;
    private final Seals seals;
    private final TokenExpiries tokens;
    private final TokenCreators tokenCreators;
    private final Clock clock;
    private final Duration sealMargin;
    private final Duration tokensWithin;

    public AttentionController(
            ReconciliationAttention reconciliation,
            PayoutAttention payouts,
            WebhookAttention webhooks,
            InvariantStore invariants,
            Seals seals,
            TokenExpiries tokens,
            TokenCreators tokenCreators,
            Clock clock,
            @Value("${ledger.seals.late-entry-margin:PT1M}") Duration sealMargin,
            @Value("${ledger.dashboard.tokens-expiring-within:P7D}") Duration tokensWithin) {
        this.reconciliation = reconciliation;
        this.payouts = payouts;
        this.webhooks = webhooks;
        this.invariants = invariants;
        this.seals = seals;
        this.tokens = tokens;
        this.tokenCreators = tokenCreators;
        this.clock = clock;
        this.sealMargin = sealMargin;
        this.tokensWithin = tokensWithin;
    }

    @GetMapping
    @RequiresPermission(Permission.DASHBOARD_VIEW)
    public AttentionResponse attention(ActiveOrganization active) {
        active.require(Permission.DASHBOARD_VIEW);
        Instant now = clock.instant();
        UUID organizationId = active.organizationId();
        List<ItemResponse> items = new ArrayList<>();
        if (active.can(Permission.RECONCILIATION_VIEW)) {
            ReconciliationAttention.Attention found = reconciliation.attention(organizationId);
            if (found.enrolled()) {
                items.add(new ItemResponse("differences_open", found.openDifferences(), found.oldestOpenAt(), null));
                long canApprove = 0;
                if (active.can(Permission.RECONCILIATION_APPROVE)) {
                    for (UUID proposer : found.pendingProposers()) {
                        boolean own = proposer.equals(active.actorId());
                        boolean ownToken = Actors.kindOf(proposer) == ActorKind.TOKEN
                                && tokenCreators
                                        .creatorOf(organizationId, proposer)
                                        .map(active.actorId()::equals)
                                        .orElse(false);
                        canApprove += own || ownToken ? 0 : 1;
                    }
                }
                items.add(new ItemResponse(
                        "adjustments_pending", found.pendingProposers().size(), null, canApprove));
            }
        }
        if (active.can(Permission.PAYOUTS_VIEW)) {
            PayoutAttention.Late late = payouts.late(organizationId, now);
            items.add(new ItemResponse("payouts_late", late.payouts(), late.oldestRequestedAt(), null));
        }
        if (active.can(Permission.WEBHOOKS_VIEW)) {
            WebhookAttention.Attention found = webhooks.attention(organizationId);
            items.add(new ItemResponse("webhook_destinations_disabled", found.disabledDestinations(), null, null));
            items.add(new ItemResponse("webhook_deliveries_failed", found.failedDeliveries(), null, null));
        }
        if (active.can(Permission.INVARIANTS_VIEW)) {
            List<InvariantResult> results = invariants.results(organizationId);
            long failing = results.stream()
                    .filter(result -> result.status() == InvariantStatus.FAILS)
                    .count();
            items.add(new ItemResponse("invariants_failing", failing, null, null));
        }
        if (active.can(Permission.SEALS_VIEW)) {
            Seals.Waiting late = seals.waitingSince(organizationId, now.minus(sealMargin));
            items.add(new ItemResponse("entries_waiting_for_seal", late.entries(), late.oldestRecordedAt(), null));
        }
        if (active.can(Permission.TOKENS_VIEW)) {
            TokenExpiries.Expiring expiring = tokens.expiring(organizationId, now, now.plus(tokensWithin));
            items.add(new ItemResponse("tokens_expiring", expiring.tokens(), expiring.soonest(), null));
        }
        return new AttentionResponse(organizationId, now, items);
    }
}
