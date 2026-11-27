package com.iamcesarcuellar.ledger.identity;

import com.fasterxml.jackson.annotation.JsonValue;
import java.util.Locale;

/**
 * Something a member may do inside the active organization. Granted to roles in {@link RolePermissions};
 * the API lists each member's permissions so that interfaces never keep a copy of that table.
 */
public enum Permission {
    /** See the organization and its settings. */
    ORGANIZATION_VIEW,
    /** Change the organization's name. */
    ORGANIZATION_RENAME,
    /** See who belongs to the organization and with which role. */
    MEMBERS_VIEW,
    /** Add members, change their role and remove them. */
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
    /** See how the events are flowing: what waits in the outbox and how far behind each consumer is. */
    EVENTS_VIEW,
    /**
     * See the reconciliation against the rail: the settlement files (and download them: they carry no personal data),
     * their reconciliation, the differences with their history, and the proof that the clearing account balances.
     */
    RECONCILIATION_VIEW,
    /** Propose the adjusting entry of a difference, withdraw one's own proposal, and read the rail's mailbox now. */
    RECONCILIATION_RESOLVE,
    /** Approve or reject another member's proposed adjustment; approving records its entry. */
    RECONCILIATION_APPROVE;

    /** The stable value used in the API, for example {@code members.manage}. */
    @JsonValue
    public String code() {
        return name().toLowerCase(Locale.ROOT).replace('_', '.');
    }
}
