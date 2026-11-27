package com.iamcesarcuellar.ledger.identity;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/** The one place where each role's permissions are defined. */
public final class RolePermissions {

    private static final Map<Role, Set<Permission>> GRANTS = new EnumMap<>(Role.class);

    static {
        GRANTS.put(Role.OWNER, EnumSet.allOf(Permission.class));
        GRANTS.put(Role.ADMIN, EnumSet.of(
                Permission.ORGANIZATION_VIEW,
                Permission.ORGANIZATION_RENAME,
                Permission.MEMBERS_VIEW,
                Permission.MEMBERS_MANAGE,
                Permission.ACCOUNTS_VIEW,
                Permission.ACCOUNTS_MANAGE,
                Permission.WALLETS_VIEW,
                Permission.WALLETS_MANAGE,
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
                Permission.RECONCILIATION_APPROVE));
        GRANTS.put(Role.OPERATOR, EnumSet.of(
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
                Permission.RECONCILIATION_RESOLVE));
        GRANTS.put(Role.VIEWER, EnumSet.of(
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
                Permission.RECONCILIATION_VIEW));
    }

    private RolePermissions() {
    }

    public static boolean grants(Role role, Permission permission) {
        return GRANTS.get(role).contains(permission);
    }

    /** The role's permissions, in declaration order. */
    public static Set<Permission> of(Role role) {
        return EnumSet.copyOf(GRANTS.get(role));
    }
}
