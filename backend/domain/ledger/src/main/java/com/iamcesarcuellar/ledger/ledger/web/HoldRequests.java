package com.iamcesarcuellar.ledger.ledger.web;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;

/** Request bodies of the hold endpoints. Amounts are JSON integers of the currency's minor unit. */
public final class HoldRequests {

    private HoldRequests() {}

    /**
     * A hold on a posting account that may not go negative: an amount from 1 to 999 999 999 999 999 in the
     * minor unit of the currency (centavos for COP), which must be the account's; how long it lasts, in
     * seconds, from 60 (1 minute) to 2 592 000 (30 days), and 604 800 (7 days) when absent; and what it is for.
     */
    public record CreateHoldRequest(
            @NotNull UUID accountId,
            @NotNull Long amount,
            @NotBlank @Size(min = 3, max = 3) String currency,
            Long expiresIn,
            @NotBlank @Size(max = 200) String description) {}

    /**
     * Where part of a capture goes: a posting account in the hold's currency, other than the held one. Named apart from a
     * payout's destination, whose schema has other members (ADR 286).
     */
    @Schema(name = "CaptureDestinationRequest")
    public record DestinationRequest(
            @NotNull UUID accountId, @NotNull Long amount) {}

    /**
     * A capture: how much of the hold (all of it when absent), and 1 to 99 destinations whose amounts add up
     * to it. Without a description, the capture's entry takes the hold's.
     */
    public record CaptureHoldRequest(
            Long amount,
            @NotNull @Size(min = 1, max = 99) List<@NotNull @Valid DestinationRequest> destinations,
            @Size(max = 200) String description) {}
}
