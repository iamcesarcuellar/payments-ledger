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
            @Schema(
                    description = "The account to set the amount aside on: an active posting account of the "
                            + "organization that may not go negative.")
            @NotNull
            UUID accountId,

            @Schema(
                    description = "The amount to set aside, in the minor unit of its currency: from 1 to "
                            + "999,999,999,999,999, and at most the account's available balance.")
            @NotNull
            Long amount,

            @Schema(
                    description = "The currency, by its ISO 4217 code. It must be the account's; lower-case "
                            + "letters are taken as capitals.")
            @NotBlank
            @Size(min = 3, max = 3)
            String currency,

            @Schema(
                    description = "How long the hold lasts before it expires, in seconds: from 60 (1 minute) "
                            + "to 2,592,000 (30 days); 604,800 (7 days) when left out.")
            Long expiresIn,

            @Schema(
                    description =
                            "What the hold is for, from 1 to 200 characters; spaces at either end are " + "removed.")
            @NotBlank
            @Size(max = 200)
            String description) {}

    /**
     * Where part of a capture goes: a posting account in the hold's currency, other than the held one. Named apart from a
     * payout's destination, whose schema has other members (ADR 286).
     */
    @Schema(name = "CaptureDestinationRequest")
    public record DestinationRequest(
            @Schema(
                    description = "The account that receives this part: an active posting account of the "
                            + "organization, in the hold's currency, other than the held account. Each "
                            + "destination names a different account.")
            @NotNull
            UUID accountId,

            @Schema(
                    description = "This part of the capture, in the minor unit of its currency, from 1 to "
                            + "999,999,999,999,999. The parts add up to the captured amount.")
            @NotNull
            Long amount) {}

    /**
     * A capture: how much of the hold (all of it when absent), and 1 to 99 destinations whose amounts add up
     * to it. Without a description, the capture's entry takes the hold's.
     */
    public record CaptureHoldRequest(
            @Schema(
                    description = "How much of the hold to capture, in the minor unit of its currency: from 1 "
                            + "to the hold's amount. The whole hold is captured when left out.")
            Long amount,

            @Schema(
                    description = "Where the captured amount goes: 1 to 99 parts whose amounts add up to the "
                            + "captured amount.")
            @NotNull
            @Size(min = 1, max = 99)
            List<@NotNull @Valid DestinationRequest> destinations,

            @Schema(
                    description = "The description of the capture's entry, at most 200 characters; the hold's "
                            + "description when left out or blank.")
            @Size(max = 200)
            String description) {}
}
