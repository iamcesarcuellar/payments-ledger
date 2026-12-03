package com.iamcesarcuellar.ledger.identity;

import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * The one place where each role's permissions are defined, and where the permissions only a person may hold are listed
 * (ADR 102): an API token's scopes never include one of them, whoever creates it.
 */
public final class RolePermissions {

    private static final Map<Role, Set<Permission>> GRANTS = new EnumMap<>(Role.class);

    /**
     * What only a person signed in to the panel does, never an API token, even one created by an owner: managing the
     * members and the ownership of the organization, seeing and managing its API tokens, reading its security trail, and
     * approving or rejecting a reconciliation adjustment, whose dual approval is by two people. Proposing an adjustment
     * is not among them.
     */
    private static final Set<Permission> PEOPLE_ONLY = Collections.unmodifiableSet(EnumSet.of(
            Permission.MEMBERS_MANAGE,
            Permission.OWNERSHIP_MANAGE,
            Permission.TOKENS_VIEW,
            Permission.TOKENS_MANAGE,
            Permission.SECURITY_VIEW,
            Permission.RECONCILIATION_APPROVE));

    static {
        GRANTS.put(Role.OWNER, EnumSet.allOf(Permission.class));
        GRANTS.put(
                Role.ADMIN,
                EnumSet.of(
                        Permission.ORGANIZATION_VIEW,
                        Permission.ORGANIZATION_RENAME,
                        Permission.MEMBERS_VIEW,
                        Permission.MEMBERS_MANAGE,
                        Permission.ACCOUNTS_VIEW,
                        Permission.ACCOUNTS_MANAGE,
                        Permission.WALLETS_VIEW,
                        Permission.WALLETS_MANAGE,
                        Permission.PERSONAL_DATA_VIEW,
                        Permission.ENTRIES_VIEW,
                        Permission.ENTRIES_RECORD,
                        Permission.HOLDS_VIEW,
                        Permission.HOLDS_MANAGE,
                        Permission.PAYMENTS_VIEW,
                        Permission.PAYMENTS_RETURN,
                        Permission.PAYMENTS_REFUND,
                        Permission.PAYOUTS_VIEW,
                        Permission.PAYOUTS_REQUEST,
                        Permission.PAYOUT_BATCHES_CLOSE,
                        Permission.KEYS_VIEW,
                        Permission.KEYS_MANAGE,
                        Permission.PRICING_VIEW,
                        Permission.PRICING_MANAGE,
                        Permission.WEBHOOKS_VIEW,
                        Permission.WEBHOOKS_MANAGE,
                        Permission.EVENTS_VIEW,
                        Permission.RECONCILIATION_VIEW,
                        Permission.RECONCILIATION_RESOLVE,
                        Permission.RECONCILIATION_APPROVE,
                        Permission.TOKENS_VIEW,
                        Permission.TOKENS_MANAGE,
                        Permission.SECURITY_VIEW,
                        Permission.REPORTS_VIEW,
                        Permission.SEALS_VIEW,
                        Permission.SEALS_MANAGE,
                        Permission.INVARIANTS_VIEW,
                        Permission.INVARIANTS_EVALUATE,
                        Permission.DASHBOARD_VIEW));
        GRANTS.put(
                Role.OPERATOR,
                EnumSet.of(
                        Permission.ORGANIZATION_VIEW,
                        Permission.MEMBERS_VIEW,
                        Permission.ACCOUNTS_VIEW,
                        Permission.WALLETS_VIEW,
                        Permission.WALLETS_MANAGE,
                        Permission.ENTRIES_VIEW,
                        Permission.HOLDS_VIEW,
                        Permission.PAYMENTS_VIEW,
                        Permission.PAYMENTS_REFUND,
                        Permission.PAYOUTS_VIEW,
                        Permission.PAYOUTS_REQUEST,
                        Permission.KEYS_VIEW,
                        Permission.KEYS_MANAGE,
                        Permission.PRICING_VIEW,
                        Permission.WEBHOOKS_VIEW,
                        Permission.EVENTS_VIEW,
                        Permission.RECONCILIATION_VIEW,
                        Permission.RECONCILIATION_RESOLVE,
                        Permission.REPORTS_VIEW,
                        Permission.SEALS_VIEW,
                        Permission.INVARIANTS_VIEW,
                        Permission.DASHBOARD_VIEW));
        GRANTS.put(
                Role.VIEWER,
                EnumSet.of(
                        Permission.ORGANIZATION_VIEW,
                        Permission.MEMBERS_VIEW,
                        Permission.ACCOUNTS_VIEW,
                        Permission.WALLETS_VIEW,
                        Permission.ENTRIES_VIEW,
                        Permission.HOLDS_VIEW,
                        Permission.PAYMENTS_VIEW,
                        Permission.PAYOUTS_VIEW,
                        Permission.KEYS_VIEW,
                        Permission.PRICING_VIEW,
                        Permission.WEBHOOKS_VIEW,
                        Permission.EVENTS_VIEW,
                        Permission.RECONCILIATION_VIEW,
                        Permission.REPORTS_VIEW,
                        Permission.SEALS_VIEW,
                        Permission.INVARIANTS_VIEW,
                        Permission.DASHBOARD_VIEW));
    }

    private RolePermissions() {}

    public static boolean grants(Role role, Permission permission) {
        return GRANTS.get(role).contains(permission);
    }

    /** The role's permissions, in declaration order. */
    public static Set<Permission> of(Role role) {
        return EnumSet.copyOf(GRANTS.get(role));
    }

    /** Whether only a person may hold the permission: no API token is ever given it, nor acts with it. */
    public static boolean isPeopleOnly(Permission permission) {
        return PEOPLE_ONLY.contains(permission);
    }

    /** The permissions only a person may hold, in declaration order. */
    public static Set<Permission> peopleOnly() {
        return EnumSet.copyOf(PEOPLE_ONLY);
    }
}
