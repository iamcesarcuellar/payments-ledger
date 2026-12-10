package com.iamcesarcuellar.ledger.pricing.web;

import com.iamcesarcuellar.ledger.common.idempotency.Idempotency;
import com.iamcesarcuellar.ledger.common.idempotency.IdempotencyKey;
import com.iamcesarcuellar.ledger.common.idempotency.IdempotencyScope;
import com.iamcesarcuellar.ledger.common.problem.ApiProblems;
import com.iamcesarcuellar.ledger.identity.ActiveOrganization;
import com.iamcesarcuellar.ledger.identity.Permission;
import com.iamcesarcuellar.ledger.identity.RequiresPermission;
import com.iamcesarcuellar.ledger.pricing.Rail;
import com.iamcesarcuellar.ledger.pricing.internal.PriceService;
import com.iamcesarcuellar.ledger.pricing.internal.PriceService.FeeChange;
import com.iamcesarcuellar.ledger.pricing.web.PricingRequests.AgentRequest;
import com.iamcesarcuellar.ledger.pricing.web.PricingRequests.CreateRuleRequest;
import com.iamcesarcuellar.ledger.pricing.web.PricingRequests.FeeRequest;
import com.iamcesarcuellar.ledger.pricing.web.PricingRequests.ReleaseRequest;
import com.iamcesarcuellar.ledger.pricing.web.PricingRequests.RuleVersionRequest;
import com.iamcesarcuellar.ledger.pricing.web.PricingRequests.VatRequest;
import com.iamcesarcuellar.ledger.pricing.web.PricingResponses.FeeTariffResponse;
import com.iamcesarcuellar.ledger.pricing.web.PricingResponses.PricingResponse;
import com.iamcesarcuellar.ledger.pricing.web.PricingResponses.ReleaseDelayResponse;
import com.iamcesarcuellar.ledger.pricing.web.PricingResponses.VatRateResponse;
import com.iamcesarcuellar.ledger.pricing.web.PricingResponses.WithholdingAgentResponse;
import com.iamcesarcuellar.ledger.pricing.web.PricingResponses.WithholdingRuleResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The prices of the active organization: the fee on incoming payments of each rail, the VAT on the fee, the
 * withholding rules, the release schedule of merchants and the details of the organization as withholding agent.
 * A change never edits a price: it adds a version that applies to the payments credited after it (ADR 49). Changes
 * accept an Idempotency-Key.
 */
@RestController
@RequestMapping("/api/v1/pricing")
public class PricingController {

    private final PriceService prices;
    private final Idempotency idempotency;

    public PricingController(PriceService prices, Idempotency idempotency) {
        this.prices = prices;
        this.idempotency = idempotency;
    }

    /** Every price, each with the version in force and its history. */
    @Operation(
            summary = "Reads the organization's prices with their history",
            description = "Reads every price of the organization, each with the version in force and every version:"
                    + " the fee merchants pay on incoming payments of the simulated instant-payment rail, the VAT"
                    + " rate on the fee, the withholding rules with their limits, the release delay of merchants'"
                    + " money, and the organization's details as withholding agent. A merchant's own exceptions are"
                    + " read through `GET /api/v1/wallets/{walletId}/pricing`.")
    @ApiProblems({})
    @GetMapping
    @RequiresPermission(Permission.PRICING_VIEW)
    public PricingResponse get(ActiveOrganization active) {
        return PricingResponse.of(prices.view(active));
    }

    /**
     * A new version of the organization's fee on incoming payments of a rail: rate of the amount, rounded half up,
     * plus a fixed part, within optional bounds; {@code enabled} false stops charging a fee.
     */
    @Operation(
            summary = "Sets a new version of the organization's fee",
            description = "Adds a version of the fee the organization's merchants pay on each incoming payment of"
                    + " the simulated instant-payment rail: its rate of the payment's amount, rounded half up, plus a"
                    + " fixed part, the sum raised to the minimum and lowered to the maximum when they are given. With"
                    + " `enabled` false the version ends the fee: merchants pay none, unless an exception of their"
                    + " own is on. A version applies to the payments credited from its `effectiveFrom` on;"
                    + " customers never pay a fee. Answers 201 with the new version.")
    @ApiProblems({})
    @ApiResponse(responseCode = "201", description = "Created", useReturnTypeSchema = true)
    @PostMapping("/fee")
    @RequiresPermission(Permission.PRICING_MANAGE)
    public ResponseEntity<FeeTariffResponse> changeFee(
            ActiveOrganization active, IdempotencyKey idempotencyKey, @Valid @RequestBody FeeRequest body) {
        return created(
                active,
                idempotencyKey,
                () -> FeeTariffResponse.of(prices.changeFee(
                        active, null, body.rail() == null ? Rail.INSTANT : body.rail(), change(body))));
    }

    /** A new version of the VAT rate on the fee; zero is allowed. */
    @Operation(
            summary = "Sets a new version of the VAT rate on the fee",
            description = "Adds a version of the VAT rate charged together with the fee: its rate of the fee charged,"
                    + " rounded half up, on each payment that pays a fee. Zero is allowed; before any version exists,"
                    + " no VAT is charged. A version applies to the payments credited from its `effectiveFrom` on."
                    + " Answers 201 with the new version.")
    @ApiProblems({})
    @ApiResponse(responseCode = "201", description = "Created", useReturnTypeSchema = true)
    @PostMapping("/vat")
    @RequiresPermission(Permission.PRICING_MANAGE)
    public ResponseEntity<VatRateResponse> changeVat(
            ActiveOrganization active, IdempotencyKey idempotencyKey, @Valid @RequestBody VatRequest body) {
        return created(active, idempotencyKey, () -> VatRateResponse.of(prices.changeVat(active, body.rate())));
    }

    /** A new version of how long merchants' money stays apart after a payment is credited (0: available at once). */
    @Operation(
            summary = "Sets a new version of the organization's release delay",
            description = "Adds a version of how long a merchant's money from an incoming payment stays set apart"
                    + " with a hold after the payment is credited, for every merchant whose own delay is not on. The"
                    + " organization's delay is always on: 0 makes the money available at once, as it is before any"
                    + " version exists. A version applies to the payments credited from its `effectiveFrom` on, and"
                    + " customers' money is never set apart. Answers 201 with the new version.")
    @ApiProblems({"release-delay-out-of-range"})
    @ApiResponse(responseCode = "201", description = "Created", useReturnTypeSchema = true)
    @PostMapping("/release")
    @RequiresPermission(Permission.PRICING_MANAGE)
    public ResponseEntity<ReleaseDelayResponse> changeRelease(
            ActiveOrganization active, IdempotencyKey idempotencyKey, @Valid @RequestBody ReleaseRequest body) {
        return created(
                active,
                idempotencyKey,
                () -> ReleaseDelayResponse.of(prices.changeRelease(
                        active, null, body.enabled() == null || body.enabled(), body.delaySeconds())));
    }

    /** A new version of the organization's details as withholding agent, which withholding summaries carry. */
    @Operation(
            summary = "Sets a new version of the withholding agent's details",
            description = "Adds a version of the organization's details as withholding agent: legal name, NIT,"
                    + " address and city. Withholding rules are switched on only once these details exist, and each"
                    + " withholding summary carries the version in force when it is made. Answers 201 with the new"
                    + " version.")
    @ApiProblems({"document-invalid"})
    @ApiResponse(responseCode = "201", description = "Created", useReturnTypeSchema = true)
    @PostMapping("/agent")
    @RequiresPermission(Permission.PRICING_MANAGE)
    public ResponseEntity<WithholdingAgentResponse> changeAgent(
            ActiveOrganization active, IdempotencyKey idempotencyKey, @Valid @RequestBody AgentRequest body) {
        return created(
                active,
                idempotencyKey,
                () -> WithholdingAgentResponse.of(
                        prices.changeAgent(active, body.legalName(), body.nit(), body.address(), body.city())));
    }

    /**
     * A new withholding rule, on unless {@code enabled} is false. A rule is switched on only once the agent's details
     * exist; at most ten are on at once, and their rates add up to at most 100 %.
     */
    @Operation(
            summary = "Creates a withholding rule",
            description = "Creates a withholding rule with its first version: a rule that is on withholds its rate"
                    + " of the amount of every incoming payment a merchant receives, rounded half up. The rule is on"
                    + " unless `enabled` is false. A rule is switched on only once the organization's details as"
                    + " withholding agent exist, at most 10 rules are on at once, and their rates add up to at most"
                    + " 100 %. The version applies to the payments credited from its `effectiveFrom` on. Answers 201"
                    + " with the rule.")
    @ApiProblems({"withholding-agent-required", "too-many-withholding-rules", "withholding-rates-exceed-total"})
    @ApiResponse(responseCode = "201", description = "Created", useReturnTypeSchema = true)
    @PostMapping("/withholdings")
    @RequiresPermission(Permission.PRICING_MANAGE)
    public ResponseEntity<WithholdingRuleResponse> createRule(
            ActiveOrganization active, IdempotencyKey idempotencyKey, @Valid @RequestBody CreateRuleRequest body) {
        return created(
                active,
                idempotencyKey,
                () -> WithholdingRuleResponse.of(prices.createRule(
                        active, body.tax(), body.name(), body.rate(), body.enabled() == null || body.enabled())));
    }

    /** A new version of a withholding rule: its name, its rate and whether it is on. */
    @Operation(
            summary = "Sets a new version of a withholding rule",
            description = "Adds a version of a withholding rule: its name, its rate and whether it is on; its tax"
                    + " never changes. A version with `enabled` true follows the same limits as a new rule: the"
                    + " withholding agent's details exist, at most 10 rules are on at once, and their rates add up to"
                    + " at most 100 %. The version applies to the payments credited from its `effectiveFrom` on."
                    + " Answers 201 with the rule, the new version as its `current`.")
    @ApiProblems({
        "withholding-rule-not-found",
        "withholding-agent-required",
        "too-many-withholding-rules",
        "withholding-rates-exceed-total"
    })
    @ApiResponse(responseCode = "201", description = "Created", useReturnTypeSchema = true)
    @PostMapping("/withholdings/{ruleId}/versions")
    @RequiresPermission(Permission.PRICING_MANAGE)
    public ResponseEntity<WithholdingRuleResponse> changeRule(
            ActiveOrganization active,
            @Parameter(description = "The withholding rule's identifier.") @PathVariable UUID ruleId,
            IdempotencyKey idempotencyKey,
            @Valid @RequestBody RuleVersionRequest body) {
        return created(
                active,
                idempotencyKey,
                () -> WithholdingRuleResponse.of(
                        prices.changeRule(active, ruleId, body.name(), body.rate(), body.enabled())));
    }

    static FeeChange change(FeeRequest body) {
        boolean enabled = body.enabled() == null || body.enabled();
        return new FeeChange(enabled, body.rate(), body.fixedAmount(), body.minimumAmount(), body.maximumAmount());
    }

    private <T> ResponseEntity<T> created(
            ActiveOrganization active, IdempotencyKey key, java.util.function.Supplier<T> change) {
        return idempotency.execute(
                key,
                IdempotencyScope.organization(active.organizationId()),
                active.actorId(),
                () -> ResponseEntity.status(HttpStatus.CREATED).body(change.get()));
    }
}
