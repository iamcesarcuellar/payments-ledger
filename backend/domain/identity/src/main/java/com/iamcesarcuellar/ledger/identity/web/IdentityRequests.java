package com.iamcesarcuellar.ledger.identity.web;

import com.iamcesarcuellar.ledger.identity.Role;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;

/**
 * Request bodies of the identity endpoints. A new password's own limits are the policy's (ADR 157); the 1,024
 * characters here only bound what a request may carry to the hash.
 */
public final class IdentityRequests {

    private IdentityRequests() {}

    public record RegisterRequest(
            @Schema(
                    description = "The e-mail address the person will sign in with; at most 254 characters, kept "
                            + "trimmed and in lower case. No other account may have it.")
            @NotBlank
            @Email
            @Size(max = 254)
            String email,

            @Schema(
                    description = "The person's name, as the panel shows it; at most 120 characters, kept without "
                            + "the spaces around it.")
            @NotBlank
            @Size(max = 120)
            String displayName,

            @Schema(
                    description = "The password, from 15 to 128 characters with the server's defaults, counted as "
                            + "Unicode code points; `GET /api/v1/auth/settings` answers the limits. Refused when, "
                            + "ignoring case and the spaces around it, it is a common password, one piece written "
                            + "again and again (a common password or up to four characters), the e-mail address or "
                            + "its part before the @, the name given, or `payments-ledger` or `paymentsledger`.")
            @NotBlank
            @Size(max = 1024)
            String password,

            @Schema(
                    description = "The name of the person's first organization, which they will own; at most 120 "
                            + "characters, kept without the spaces around it.")
            @NotBlank
            @Size(max = 120)
            String organizationName) {

        @Override
        public String toString() {
            return "RegisterRequest[email=" + email + "]";
        }
    }

    public record LoginRequest(
            @Schema(
                    description = "The e-mail address the person registered with, compared trimmed and in lower "
                            + "case; at most 254 characters.")
            @NotBlank
            @Size(max = 254)
            String email,

            @Schema(description = "The person's password; at most 1,024 characters.") @NotBlank @Size(max = 1024)
            String password) {

        @Override
        public String toString() {
            return "LoginRequest[email=" + email + "]";
        }
    }

    /** A signed-in person's own password: the one they have, and the one they choose (ADR 205). */
    public record ChangePasswordRequest(
            @Schema(description = "The person's current password; at most 1,024 characters.")
            @NotBlank
            @Size(max = 1024)
            String currentPassword,

            @Schema(
                    description = "The new password, under the rules of a registration: from 15 to 128 characters "
                            + "with the server's defaults, counted as Unicode code points. Refused when, ignoring "
                            + "case and the spaces around it, it is a common password, one piece written again and "
                            + "again (a common password or up to four characters), the person's e-mail address or "
                            + "its part before the @, their name, or `payments-ledger` or `paymentsledger`.")
            @NotBlank
            @Size(max = 1024)
            String newPassword) {

        @Override
        public String toString() {
            return "ChangePasswordRequest[]";
        }
    }

    public record OrganizationNameRequest(
            @Schema(
                    description =
                            "The organization's name; at most 120 characters, kept without the spaces " + "around it.")
            @NotBlank
            @Size(max = 120)
            String name) {}

    /** An invitation to the organization: the address to invite and the role it will hold. */
    public record InviteRequest(
            @Schema(
                    description = "The e-mail address to invite; at most 254 characters, kept trimmed and in lower "
                            + "case.")
            @NotBlank
            @Email
            @Size(max = 254)
            String email,

            @Schema(
                    description = "The role the person will hold once the invitation becomes a membership. "
                            + "`owner`: every permission; `admin`: every permission but `ownership.manage`; "
                            + "`operator`: a viewer's permissions, plus `wallets.manage`, `payments.refund`, "
                            + "`payouts.request`, `keys.manage` and `reconciliation.resolve`; `viewer`: every "
                            + "permission ending in `.view` but `personal.data.view`, `tokens.view` and "
                            + "`security.view`.")
            @NotNull
            Role role) {}

    public record ChangeRoleRequest(
            @Schema(
                    description = "The role the member will hold from now on. "
                            + "`owner`: every permission; `admin`: every permission but `ownership.manage`; "
                            + "`operator`: a viewer's permissions, plus `wallets.manage`, `payments.refund`, "
                            + "`payouts.request`, `keys.manage` and `reconciliation.resolve`; `viewer`: every "
                            + "permission ending in `.view` but `personal.data.view`, `tokens.view` and "
                            + "`security.view`.")
            @NotNull
            Role role) {}

    /**
     * A new API token: its name, its scopes (permission codes such as payments.view) and, optionally, when it expires;
     * without one it never does.
     */
    public record CreateTokenRequest(
            @Schema(
                    description = "The token's name; at most 80 characters, kept without the spaces around it. No "
                            + "other token of the organization that is not revoked may have it.")
            @NotBlank
            @Size(max = 80)
            String name,

            @Schema(
                    description = "What the token may do: from 1 to 64 permission codes, each granted by the "
                            + "creator's role; a code given twice is kept once. The token keeps them in the order "
                            + "listed here. "
                            + "`organization.view`: see the organization; `organization.rename`: change its name; "
                            + "`members.view`: see the members and their roles; `accounts.view`: see the chart of "
                            + "accounts and the currencies; `accounts.manage`: create, rename, close and reopen the "
                            + "organization's own accounts; `wallets.view`: see wallets and their holders; "
                            + "`wallets.manage`: create, close and reopen wallets; `personal.data.view`: see a "
                            + "merchant's identity document whole on the withholding summary; `entries.view`: see "
                            + "journal entries and balances; `entries.record`: record manual journal entries and "
                            + "reverse entries; `holds.view`: see holds; `holds.manage`: place, capture and release "
                            + "holds; `payments.view`: see incoming payments, their entries and their returns; "
                            + "`payments.return`: return an incoming payment to its payer; `payments.refund`: refund "
                            + "part or all of an incoming payment to its payer; `payouts.view`: see payouts, their "
                            + "batches and files, and the bank accounts wallets are paid out to; `payouts.request`: "
                            + "request and cancel payouts, and add and deactivate those bank accounts; "
                            + "`payout.batches.close`: close the payout batch before its scheduled cutoff and download "
                            + "batch files; `keys.view`: see the payment keys of wallets; `keys.manage`: register and "
                            + "cancel payment keys and generate their QR codes; `pricing.view`: see the fee and its "
                            + "VAT, the withholding rules, the release schedule, the withholding agent's details, "
                            + "merchants' exceptions and their withholding summaries; `pricing.manage`: change the "
                            + "fee and its VAT, the withholding rules, the release schedule, the withholding agent's "
                            + "details and merchants' exceptions; `webhooks.view`: see webhook destinations, never "
                            + "their secrets, and their deliveries with every attempt; `webhooks.manage`: create, "
                            + "pause, resume and disable webhook destinations, rotate their secrets and resend "
                            + "deliveries; `events.view`: see the system's health; `reconciliation.view`: see the "
                            + "reconciliation against the simulated instant-payment rail; `reconciliation.resolve`: "
                            + "propose the adjusting entry of a difference, withdraw one's own proposal, and read the "
                            + "rail's mailbox now; `reports.view`: see and download the reports: statements, the "
                            + "trial balance and merchants' settlements; `seals.view`: see the ledger's seals; "
                            + "`seals.manage`: seal waiting entries now and verify the chain of seals; "
                            + "`invariants.view`: see the invariants' results and their failures; "
                            + "`invariants.evaluate`: evaluate the invariants now; `dashboard.view`: see the dashboard."
                            + " `members.manage`, `ownership.manage`, `reconciliation.approve`, `tokens.view`, "
                            + "`tokens.manage` and `security.view` are refused: only a person holds them.")
            @Size(max = 64)
            List<String> scopes,

            @Schema(
                    description = "When the token expires, kept to the millisecond: at least 1 minute after "
                            + "the request, and at most 366 days after it with the server's defaults. Left out or "
                            + "null, the token never expires.")
            Instant expiresAt) {}
}
