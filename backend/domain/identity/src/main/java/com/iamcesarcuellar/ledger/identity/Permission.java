package com.iamcesarcuellar.ledger.identity;

import com.fasterxml.jackson.annotation.JsonValue;
import java.util.Locale;

/**
 * Something a member may do inside the active organization. Granted to roles in {@link RolePermissions};
 * the API lists each member's permissions so that interfaces never keep a copy of that table. An API token's
 * scopes are permissions too, never one that only a person may hold ({@link RolePermissions#isPeopleOnly}).
 */
public enum Permission {
    /** See the organization and its settings. */
    ORGANIZATION_VIEW,
    /** Change the organization's name. */
    ORGANIZATION_RENAME,
    /** See who belongs to the organization and with which role. */
    MEMBERS_VIEW,
    /** Invite members, cancel their invitations, change their role and remove them. */
    MEMBERS_MANAGE,
    /** Grant the owner role, or change or remove a member who is an owner. */
    OWNERSHIP_MANAGE,
    /** See the chart of accounts and the currencies. */
    ACCOUNTS_VIEW,
    /** Create, rename, close and reopen the organization's own accounts. */
    ACCOUNTS_MANAGE,
    /** See wallets and their holders. */
    WALLETS_VIEW,
    /** Create, close and reopen wallets. */
    WALLETS_MANAGE,
    /**
     * See a person's identity document whole where an answer must carry it whole: the merchant's document on the
     * withholding summary. Everywhere else documents and bank account numbers are masked, whoever asks (ADR 180).
     */
    PERSONAL_DATA_VIEW,
    /** See journal entries and the balances they produce. */
    ENTRIES_VIEW,
    /** Record manual journal entries and reverse entries. */
    ENTRIES_RECORD,
    /** See holds: money set aside on an account until it is captured, released or expires. */
    HOLDS_VIEW,
    /** Place holds, capture them and release them. */
    HOLDS_MANAGE,
    /** See incoming payments, their entries and their returns. */
    PAYMENTS_VIEW,
    /** Return an incoming payment to its payer through the rail. */
    PAYMENTS_RETURN,
    /** Refund part or all of an incoming payment to its payer through the rail. */
    PAYMENTS_REFUND,
    /** See payouts, their batches and files, and the bank accounts wallets are paid out to. */
    PAYOUTS_VIEW,
    /** Request and cancel payouts, and add and deactivate the bank accounts wallets are paid out to. */
    PAYOUTS_REQUEST,
    /**
     * Close the payout batch at once, before the scheduled cutoff, and download batch files, which carry the holders'
     * documents and bank account numbers.
     */
    PAYOUT_BATCHES_CLOSE,
    /** See the payment keys of wallets. */
    KEYS_VIEW,
    /** Register and cancel the payment keys of wallets, and generate their QR codes. */
    KEYS_MANAGE,
    /**
     * See the fee on incoming payments, the VAT on it, the withholding rules, the release schedule, the withholding
     * agent's details, merchants' exceptions and their withholding summaries.
     */
    PRICING_VIEW,
    /** Change the fee, the VAT on it, the withholding rules, the release schedule, the agent's details and exceptions. */
    PRICING_MANAGE,
    /** See the webhook destinations, never their secrets, and their deliveries with every attempt. */
    WEBHOOKS_VIEW,
    /** Create, pause, resume and disable webhook destinations, rotate their secrets and resend deliveries. */
    WEBHOOKS_MANAGE,
    /**
     * See the system's health: what waits in the outbox, how far behind each consumer is, the projections and the
     * background jobs, as counts and ages of the whole system, never another organization's data (ADR 116).
     */
    EVENTS_VIEW,
    /**
     * See the reconciliation against the rail: the settlement files (and download them: they carry no personal data),
     * their reconciliation, the differences with their history, and the proof that the clearing account balances.
     */
    RECONCILIATION_VIEW,
    /** Propose the adjusting entry of a difference, withdraw one's own proposal, and read the rail's mailbox now. */
    RECONCILIATION_RESOLVE,
    /** Approve or reject another member's proposed adjustment; approving records its entry. */
    RECONCILIATION_APPROVE,
    /** See the organization's API tokens: their names, scopes, status and last use, never their secrets. */
    TOKENS_VIEW,
    /** Create API tokens, whose secret is shown once, and revoke them. */
    TOKENS_MANAGE,
    /**
     * See the organization's security trail: sign-ins and their failures, waits, sign-outs, password changes and their
     * failures, tokens, invitations, roles, removals and decisions on adjustments, with who, when and from which address
     * (ADR 181, 205).
     */
    SECURITY_VIEW,
    /** See and download the reports: an account's or a wallet's statement, the trial balance and a merchant's settlement. */
    REPORTS_VIEW,
    /** See the seals of the ledger: what each covers, its fingerprints, and how many entries wait for one. */
    SEALS_VIEW,
    /** Seal now the entries that wait for a seal, and verify the organization's chain of seals. */
    SEALS_MANAGE,
    /** See the results of the organization's invariants, with their numbers, and the history of their failures. */
    INVARIANTS_VIEW,
    /** Evaluate the organization's invariants now. */
    INVARIANTS_EVALUATE,
    /**
     * See the dashboard: the organization's balance by purpose, its accounting equation, the customer-funds indicator, its
     * activity and what asks for attention (each item only to whoever may see what it is about).
     */
    DASHBOARD_VIEW;

    /** The stable value used in the API, for example {@code members.manage}. */
    @JsonValue
    public String code() {
        return name().toLowerCase(Locale.ROOT).replace('_', '.');
    }

    /** The permission of that code, such as {@code payments.view}; nothing for a code no permission has. */
    public static java.util.Optional<Permission> find(String code) {
        if (code == null) {
            return java.util.Optional.empty();
        }
        for (Permission permission : values()) {
            if (permission.code().equals(code)) {
                return java.util.Optional.of(permission);
            }
        }
        return java.util.Optional.empty();
    }
}
