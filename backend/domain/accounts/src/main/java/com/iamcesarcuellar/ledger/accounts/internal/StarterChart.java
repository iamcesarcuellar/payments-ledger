package com.iamcesarcuellar.ledger.accounts.internal;

import static com.iamcesarcuellar.ledger.accounts.AccountPurpose.ASSETS;
import static com.iamcesarcuellar.ledger.accounts.AccountPurpose.BANK_COSTS;
import static com.iamcesarcuellar.ledger.accounts.AccountPurpose.CAPITAL;
import static com.iamcesarcuellar.ledger.accounts.AccountPurpose.CUSTOMER_WALLETS;
import static com.iamcesarcuellar.ledger.accounts.AccountPurpose.EQUITY;
import static com.iamcesarcuellar.ledger.accounts.AccountPurpose.EXPENSES;
import static com.iamcesarcuellar.ledger.accounts.AccountPurpose.FEE_INCOME;
import static com.iamcesarcuellar.ledger.accounts.AccountPurpose.INCOME;
import static com.iamcesarcuellar.ledger.accounts.AccountPurpose.INCOMING_PAYMENTS_TO_RETURN;
import static com.iamcesarcuellar.ledger.accounts.AccountPurpose.LIABILITIES;
import static com.iamcesarcuellar.ledger.accounts.AccountPurpose.MERCHANT_WALLETS;
import static com.iamcesarcuellar.ledger.accounts.AccountPurpose.PAYOUTS_IN_TRANSIT;
import static com.iamcesarcuellar.ledger.accounts.AccountPurpose.PAYOUTS_TO_RETURN;
import static com.iamcesarcuellar.ledger.accounts.AccountPurpose.PAYOUT_BANK;
import static com.iamcesarcuellar.ledger.accounts.AccountPurpose.RAIL_CLEARING;
import static com.iamcesarcuellar.ledger.accounts.AccountPurpose.RAIL_COSTS;
import static com.iamcesarcuellar.ledger.accounts.AccountPurpose.RECONCILIATION_ADJUSTMENTS;
import static com.iamcesarcuellar.ledger.accounts.AccountPurpose.UNIDENTIFIED_RAIL_FUNDS;
import static com.iamcesarcuellar.ledger.accounts.AccountPurpose.VAT_PAYABLE;
import static com.iamcesarcuellar.ledger.accounts.AccountPurpose.WITHHOLDINGS_PAYABLE;

import com.iamcesarcuellar.ledger.accounts.AccountPurpose;
import com.iamcesarcuellar.ledger.accounts.AccountType;
import java.util.List;

/**
 * The system accounts every organization has from the moment it is created. This is the product's own
 * example chart, not Colombia's PUC nor any official catalogue. System accounts carry no balance
 * constraint: the busiest of them must never make the ledger wait.
 *
 * <p>To add a system account: append an entry (after its parent) and raise {@link #VERSION} by one.
 * Charts of existing organizations are brought up to date when the API starts ({@link ChartUpgrader}).
 * Four-digit codes are reserved to system accounts, so a new entry can never collide with an
 * account an organization created itself.
 */
final class StarterChart {

    /**
     * 2: adds 2600, incoming payments to return. 3: adds 2700, payouts to return to holders. 4: adds 2800, unidentified
     * rail funds.
     */
    static final int VERSION = 4;

    /** A system account; {@code currency} is empty for groups and {@code parent} for the five classes. */
    record Entry(
            String code,
            String name,
            AccountType type,
            AccountPurpose purpose,
            AccountPurpose parent,
            String currency) {

        boolean isGroup() {
            return currency == null;
        }
    }

    static final List<Entry> ENTRIES = List.of(
            group("1000", "Assets", AccountType.ASSET, ASSETS, null),
            posting("1100", "Instant-payment rail clearing", AccountType.ASSET, RAIL_CLEARING, ASSETS, "COP"),
            posting("1200", "Payout bank", AccountType.ASSET, PAYOUT_BANK, ASSETS, "COP"),
            posting("1201", "Payout bank", AccountType.ASSET, PAYOUT_BANK, ASSETS, "USD"),
            group("2000", "Liabilities", AccountType.LIABILITY, LIABILITIES, null),
            group("2100", "Customer wallets", AccountType.LIABILITY, CUSTOMER_WALLETS, LIABILITIES),
            group("2200", "Merchant wallets", AccountType.LIABILITY, MERCHANT_WALLETS, LIABILITIES),
            posting("2300", "Payouts in transit", AccountType.LIABILITY, PAYOUTS_IN_TRANSIT, LIABILITIES, "COP"),
            posting("2301", "Payouts in transit", AccountType.LIABILITY, PAYOUTS_IN_TRANSIT, LIABILITIES, "USD"),
            posting("2400", "VAT payable", AccountType.LIABILITY, VAT_PAYABLE, LIABILITIES, "COP"),
            posting("2500", "Withholdings payable", AccountType.LIABILITY, WITHHOLDINGS_PAYABLE, LIABILITIES, "COP"),
            posting(
                    "2600",
                    "Incoming payments to return",
                    AccountType.LIABILITY,
                    INCOMING_PAYMENTS_TO_RETURN,
                    LIABILITIES,
                    "COP"),
            posting(
                    "2700",
                    "Payouts to return to holders",
                    AccountType.LIABILITY,
                    PAYOUTS_TO_RETURN,
                    LIABILITIES,
                    "COP"),
            posting(
                    "2800",
                    "Unidentified rail funds",
                    AccountType.LIABILITY,
                    UNIDENTIFIED_RAIL_FUNDS,
                    LIABILITIES,
                    "COP"),
            group("3000", "Equity", AccountType.EQUITY, EQUITY, null),
            posting("3100", "Capital", AccountType.EQUITY, CAPITAL, EQUITY, "COP"),
            group("4000", "Income", AccountType.INCOME, INCOME, null),
            posting("4100", "Fee income", AccountType.INCOME, FEE_INCOME, INCOME, "COP"),
            group("5000", "Expenses", AccountType.EXPENSE, EXPENSES, null),
            posting("5100", "Instant-payment rail costs", AccountType.EXPENSE, RAIL_COSTS, EXPENSES, "COP"),
            posting("5200", "Bank costs", AccountType.EXPENSE, BANK_COSTS, EXPENSES, "COP"),
            posting("5201", "Bank costs", AccountType.EXPENSE, BANK_COSTS, EXPENSES, "USD"),
            posting(
                    "5300",
                    "Reconciliation adjustments",
                    AccountType.EXPENSE,
                    RECONCILIATION_ADJUSTMENTS,
                    EXPENSES,
                    "COP"));

    private StarterChart() {}

    /** Purpose and currency identify a system account inside its organization. */
    static String key(AccountPurpose purpose, String currency) {
        return currency == null ? purpose.code() : purpose.code() + "/" + currency;
    }

    private static Entry group(
            String code, String name, AccountType type, AccountPurpose purpose, AccountPurpose parent) {
        return new Entry(code, name, type, purpose, parent, null);
    }

    private static Entry posting(
            String code,
            String name,
            AccountType type,
            AccountPurpose purpose,
            AccountPurpose parent,
            String currency) {
        return new Entry(code, name, type, purpose, parent, currency);
    }
}
