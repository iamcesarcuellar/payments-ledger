package com.iamcesarcuellar.ledger.accounts.web;

import com.iamcesarcuellar.ledger.accounts.AccountKind;
import com.iamcesarcuellar.ledger.accounts.BalanceConstraint;
import com.iamcesarcuellar.ledger.accounts.DocumentType;
import com.iamcesarcuellar.ledger.accounts.HolderKind;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/** Request bodies of the accounts endpoints. */
public final class AccountsRequests {

    private AccountsRequests() {}

    /**
     * An account of the organization's own, under a group of the chart. Its type is the parent's; its
     * code is the parent's code, a dot and a segment, such as {@code 5000.TRAVEL}. Posting accounts
     * need a currency; groups have none, and no balance constraint.
     */
    public record CreateAccountRequest(
            @NotNull
            @Schema(
                    description = "The identifier of the group the account goes under: an active group of"
                            + " the chart, other than the customer and merchant wallet groups. The account"
                            + " takes the group's type.")
            UUID parentId,

            @NotBlank
            @Size(max = 64)
            @Schema(
                    description = "The account's code, at most 64 characters: the parent's code, a dot and 1"
                            + " to 12 letters or digits, such as `5000.TRAVEL`. Surrounding spaces are"
                            + " dropped and letters are uppercased; no other account of the organization may"
                            + " have the code.")
            String code,

            @NotBlank
            @Size(max = 120)
            @Schema(description = "The account's name, at most 120 characters; surrounding spaces are" + " dropped.")
            String name,

            @NotNull
            @Schema(
                    description = "Whether the account gathers other accounts or receives entries. `group`:"
                            + " gathers other accounts and receives no entries; `posting`: receives entries,"
                            + " in one currency.")
            AccountKind kind,

            @Size(max = 3)
            @Schema(
                    description = "The currency, by its ISO 4217 code, in upper or lower case: one of the"
                            + " currencies the API lists. A posting account needs one and a group takes"
                            + " none; a blank value counts as left out.")
            String currency,

            @Schema(
                    description = "What the ledger enforces on the account's balance. `none`: the balance may"
                            + " go below zero; `non_negative`: the balance, less what holds set aside, may not"
                            + " go below zero. Left out means `none`, the only value a group takes.")
            BalanceConstraint balanceConstraint) {}

    public record RenameAccountRequest(
            @NotBlank
            @Size(max = 120)
            @Schema(
                    description =
                            "The account's new name, at most 120 characters; surrounding spaces are" + " dropped.")
            String name) {}

    /**
     * A holder's identity document: {@code cc}, {@code ce}, {@code nit} or {@code pp} and its number. A NIT
     * carries its check digit after the number (999000222-3); dots and spaces are left out.
     */
    public record DocumentRequest(
            @NotNull
            @Schema(
                    description = "The kind of document. `cc`: citizenship card; `ce`: foreigner's identity"
                            + " card; `nit`: tax identification number, with its check digit; `pp`:"
                            + " passport.")
            DocumentType type,

            @NotBlank
            @Size(max = 24)
            @Schema(
                    description = "The document's number, at most 24 characters; dots and spaces are dropped"
                            + " and letters are uppercased. For `cc` and `ce`, 3 to 10 digits not starting"
                            + " with 0; for `nit`, 5 to 15 digits and then the check digit that matches them,"
                            + " with or without a hyphen before it; for `pp`, 5 to 20 letters or digits.")
            String number) {}

    /**
     * The holder of a new wallet. An existing holder is found by its reference; the name and the document are
     * used only for a new one.
     */
    public record HolderRequest(
            @NotNull
            @Schema(
                    description = "The holder's kind; a holder that exists already must have this kind."
                            + " `customer`: its wallets go under the customer wallets group; `merchant`: its"
                            + " wallets go under the merchant wallets group, and its incoming payments go"
                            + " through the organization's pricing.")
            HolderKind kind,

            @NotBlank
            @Size(max = 120)
            @Schema(
                    description = "The holder's name, at most 120 characters; surrounding spaces are dropped."
                            + " Only a new holder takes it, and the wallet's account is named after the"
                            + " holder.")
            String name,

            @NotBlank
            @Size(max = 64)
            @Schema(
                    description = "The organization's own reference for the holder, at most 64 characters;"
                            + " surrounding spaces are dropped. The holder with this reference gets the"
                            + " wallet; when no holder has it, a new holder is created.")
            String externalReference,

            @Valid
            @Schema(
                    description = "The holder's identity document; may be left out and given later. Only a new"
                            + " holder takes it, and then no other holder of the organization may have it. For"
                            + " a holder that exists it changes nothing, but its number is still checked"
                            + " against its type.")
            DocumentRequest document) {}

    public record CreateWalletRequest(
            @NotNull
            @Valid
            @Schema(
                    description =
                            "The wallet's holder: the existing holder with this external reference, or" + " a new one.")
            HolderRequest holder,

            @NotBlank
            @Size(min = 3, max = 3)
            @Schema(
                    description = "The currency, by its ISO 4217 code, in upper or lower case: one of the"
                            + " currencies the API lists. A holder has at most one wallet in each currency.")
            String currency) {}
}
