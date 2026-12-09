package com.iamcesarcuellar.ledger.ledger.reports;

import com.iamcesarcuellar.ledger.accounts.AccountDirectory;
import com.iamcesarcuellar.ledger.accounts.AccountPurpose;
import com.iamcesarcuellar.ledger.accounts.AccountType;
import com.iamcesarcuellar.ledger.accounts.ChartAccount;
import com.iamcesarcuellar.ledger.identity.ActiveOrganization;
import com.iamcesarcuellar.ledger.identity.Permission;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The organization's balance by purpose of its chart (ADR 117), for the dashboard: from the ledger itself, every account's
 * materialized balance with the deltas still pending (the balance the trial balance compares its closing balances with,
 * and the one every account and group shows), read in one snapshot, currency by currency; COP and USD are never added
 * together. Three parts: the position (money at the rail and at the bank; what is owed to customers' and merchants'
 * wallets, with what is held and what is available; payouts in transit; taxes and withholdings payable; what is to be
 * returned and the unidentified funds; equity, income and expenses); the accounting equation, assets equal liabilities
 * plus equity plus income minus expenses, with its numbers; and the customer-funds indicator, what is owed to customers
 * against the money at the rail and at the bank. It is a management view made with the example chart, not a financial
 * statement; an equation that does not hold is shown as such, never hidden: it would be a defect of the product.
 */
@Service
public class OrganizationBalanceService {

    /** One line of the position: its purpose, its balance on its normal side, and, for wallets, held and available. */
    public record PositionLine(
            @Schema(
                    description = "What the line sums: the purpose of its accounts, or of the group above "
                            + "them. Lines come in this order. `rail_clearing`: money in transit through the "
                            + "simulated instant-payment rail until it settles; `payout_bank`: the bank "
                            + "account payouts are paid from; `customer_wallets`: customers' wallet "
                            + "accounts; `merchant_wallets`: merchants' wallet accounts; "
                            + "`payouts_in_transit`: payouts that left their wallet and that the simulated "
                            + "bank has not paid or rejected yet; `vat_payable`: VAT charged on fees, owed "
                            + "to the tax authority; `withholdings_payable`: amounts withheld, owed to the "
                            + "tax authority; `incoming_payments_to_return`: incoming payments for a wallet "
                            + "that no longer took them, owed back to the payer; `payouts_to_return`: "
                            + "payouts rejected or returned after their wallet was closed, owed back to its "
                            + "holder; `unidentified_rail_funds`: money the rail's settlement file shows and "
                            + "the ledger has not identified, owed until it is; `equity`: the class of the "
                            + "owners' stake; `income`: the class of what the organization earns; "
                            + "`expenses`: the class of what the organization spends.")
            AccountPurpose purpose,

            @Schema(
                    description = "The sum of the balances of the posting accounts of that purpose, or under a "
                            + "group of it, each on its normal side, in the minor unit of its currency.")
            long balance,

            @Schema(
                    description = "What holds set aside of that balance, in the minor unit of its currency; "
                            + "only on the two wallet lines, null on the others.")
            Long held,

            @Schema(
                    description = "The balance minus what is held, in the minor unit of its currency; only on "
                            + "the two wallet lines, null on the others.")
            Long available,

            @Schema(
                    description = "The identifiers of the posting accounts the line sums when no group has its "
                            + "purpose; empty when a group has it, named by `groupId`.")
            List<UUID> accountIds,

            @Schema(description = "The identifier of the group that has the line's purpose; null when none has it.")
            UUID groupId,

            @Schema(description = "How many posting accounts the line sums.")
            int accounts) {}

    /** Assets = liabilities + equity + income - expenses, each class's balance on its normal side. */
    public record Equation(
            @Schema(
                    description = "What the asset accounts add up to, each on its normal side, in the minor "
                            + "unit of its currency.")
            long assets,

            @Schema(
                    description = "What the liability accounts add up to, each on its normal side, in the "
                            + "minor unit of its currency.")
            long liabilities,

            @Schema(
                    description = "What the equity accounts add up to, each on its normal side, in the minor "
                            + "unit of its currency.")
            long equity,

            @Schema(
                    description = "What the income accounts add up to, each on its normal side, in the minor "
                            + "unit of its currency.")
            long income,

            @Schema(
                    description = "What the expense accounts add up to, each on its normal side, in the minor "
                            + "unit of its currency.")
            long expenses,

            @Schema(description = "The left side, `assets`, in the minor unit of its currency.")
            long left,

            @Schema(
                    description = "The right side, `liabilities` plus `equity` plus `income` minus `expenses`, "
                            + "in the minor unit of its currency.")
            long right,

            @Schema(description = "Whether both sides are equal.")
            boolean holds) {}

    /**
     * What is owed to customers (wallets of customers and merchants, payouts in transit, payments and payouts to return and
     * unidentified funds) against what there is to pay it (the rail and the bank), and the difference: what there is minus
     * what is owed. An indicator of this product, not a rule of any authority.
     */
    public record CustomerFunds(
            @Schema(description = "What customers' wallets hold, in the minor unit of its currency.")
            long customerWallets,

            @Schema(description = "What merchants' wallets hold, in the minor unit of its currency.")
            long merchantWallets,

            @Schema(
                    description = "Payouts that left their wallet and that the simulated bank has not paid or "
                            + "rejected yet, in the minor unit of its currency.")
            long payoutsInTransit,

            @Schema(
                    description = "Incoming payments for a wallet that no longer took them, owed back to the "
                            + "payer, in the minor unit of its currency.")
            long incomingPaymentsToReturn,

            @Schema(
                    description = "Payouts rejected or returned after their wallet was closed, owed back to "
                            + "its holder, in the minor unit of its currency.")
            long payoutsToReturn,

            @Schema(
                    description = "Money the rail's settlement file shows and the ledger has not identified, "
                            + "in the minor unit of its currency.")
            long unidentifiedRailFunds,

            @Schema(
                    description = "What is owed: `customerWallets`, `merchantWallets`, `payoutsInTransit`,"
                            + " `incomingPaymentsToReturn`, `payoutsToReturn` and `unidentifiedRailFunds` added up,"
                            + " in the minor unit of its currency.")
            long owed,

            @Schema(
                    description = "The balance of the rail clearing account, money at the simulated "
                            + "instant-payment rail, in the minor unit of its currency.")
            long railClearing,

            @Schema(
                    description = "The balance of the payout bank account, money at the simulated bank, in the "
                            + "minor unit of its currency.")
            long payoutBank,

            @Schema(
                    description = "What there is to pay with: `railClearing` plus `payoutBank`, in the minor "
                            + "unit of its currency.")
            long available,

            @Schema(
                    description = "`available` minus `owed`, in the minor unit of its currency; below 0 when "
                            + "the money at the rail and at the bank does not cover what is owed.")
            long difference) {}

    public record CurrencyBalance(
            @Schema(description = "The currency, by its ISO 4217 code.")
            String currency,

            @Schema(
                    description = "The position's lines, in the order of `purpose`; a line appears only when "
                            + "the chart has an account or a group of its purpose in this currency.")
            List<PositionLine> position,

            @Schema(
                    description = "The accounting equation of the example chart: assets equal liabilities plus "
                            + "equity plus income minus expenses.")
            Equation equation,

            @Schema(
                    description = "What is owed to customers, against the money at the rail and at the bank: "
                            + "an indicator of this product, not a rule of any authority.")
            CustomerFunds customerFunds) {}

    public record OrganizationBalance(
            @Schema(description = "The organization's identifier.")
            UUID organizationId,

            @Schema(description = "When the balances were read, all in one snapshot.")
            Instant asOf,

            @Schema(
                    description = "The balance in each currency the organization has posting accounts in, by "
                            + "currency code; currencies are never added together.")
            List<CurrencyBalance> currencies) {}

    /** The purposes the position shows, in its order: posting accounts by purpose, or groups by purpose. */
    private static final List<AccountPurpose> POSITION = List.of(
            AccountPurpose.RAIL_CLEARING,
            AccountPurpose.PAYOUT_BANK,
            AccountPurpose.CUSTOMER_WALLETS,
            AccountPurpose.MERCHANT_WALLETS,
            AccountPurpose.PAYOUTS_IN_TRANSIT,
            AccountPurpose.VAT_PAYABLE,
            AccountPurpose.WITHHOLDINGS_PAYABLE,
            AccountPurpose.INCOMING_PAYMENTS_TO_RETURN,
            AccountPurpose.PAYOUTS_TO_RETURN,
            AccountPurpose.UNIDENTIFIED_RAIL_FUNDS,
            AccountPurpose.EQUITY,
            AccountPurpose.INCOME,
            AccountPurpose.EXPENSES);

    private record Figures(long balance, long held) {}

    private final JdbcClient jdbc;
    private final AccountDirectory accounts;
    private final Clock clock;

    public OrganizationBalanceService(JdbcClient jdbc, AccountDirectory accounts, Clock clock) {
        this.jdbc = jdbc;
        this.accounts = accounts;
        this.clock = clock;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public OrganizationBalance read(ActiveOrganization active) {
        active.require(Permission.DASHBOARD_VIEW);
        Instant asOf = clock.instant();
        Map<UUID, Figures> figures = figures(active.organizationId());
        List<String> currencies = jdbc.sql("""
                        SELECT DISTINCT currency FROM ledger.balances WHERE organization_id = :organizationId
                        ORDER BY currency""")
                .param("organizationId", active.organizationId())
                .query(String.class)
                .list();
        List<CurrencyBalance> result = new ArrayList<>();
        for (String currency : currencies) {
            result.add(currency(accounts.chart(active.organizationId(), currency), figures, currency));
        }
        return new OrganizationBalance(active.organizationId(), asOf, result);
    }

    private CurrencyBalance currency(List<ChartAccount> chart, Map<UUID, Figures> figures, String currency) {
        Map<UUID, ChartAccount> byId = new HashMap<>();
        chart.forEach(account -> byId.put(account.id(), account));
        Map<AccountType, Long> classes = new EnumMap<>(AccountType.class);
        for (AccountType type : AccountType.values()) {
            classes.put(type, 0L);
        }
        Map<AccountPurpose, long[]> byPurpose = new EnumMap<>(AccountPurpose.class);
        Map<AccountPurpose, List<UUID>> idsByPurpose = new EnumMap<>(AccountPurpose.class);
        Map<AccountPurpose, UUID> groups = new EnumMap<>(AccountPurpose.class);
        for (ChartAccount account : chart) {
            if (!account.isPosting() && account.purpose() != null) {
                groups.put(account.purpose(), account.id());
            }
        }
        for (ChartAccount account : chart) {
            if (!account.isPosting()) {
                continue;
            }
            Figures f = figures.getOrDefault(account.id(), new Figures(0, 0));
            classes.merge(account.type(), f.balance(), Math::addExact);
            // The account counts for its own purpose, and for the purpose of every group above it.
            List<AccountPurpose> purposes = new ArrayList<>();
            if (account.purpose() != null) {
                purposes.add(account.purpose());
            }
            UUID parent = account.parentId();
            while (parent != null && byId.containsKey(parent)) {
                ChartAccount group = byId.get(parent);
                if (group.purpose() != null) {
                    purposes.add(group.purpose());
                }
                parent = group.parentId();
            }
            for (AccountPurpose purpose : purposes) {
                long[] sum = byPurpose.computeIfAbsent(purpose, key -> new long[3]);
                sum[0] = Math.addExact(sum[0], f.balance());
                sum[1] = Math.addExact(sum[1], f.held());
                sum[2]++;
                idsByPurpose.computeIfAbsent(purpose, key -> new ArrayList<>()).add(account.id());
            }
        }
        List<PositionLine> position = new ArrayList<>();
        for (AccountPurpose purpose : POSITION) {
            long[] sum = byPurpose.get(purpose);
            if (sum == null && !groups.containsKey(purpose)) {
                continue;
            }
            long balance = sum == null ? 0 : sum[0];
            boolean wallets = purpose == AccountPurpose.CUSTOMER_WALLETS || purpose == AccountPurpose.MERCHANT_WALLETS;
            long held = sum == null ? 0 : sum[1];
            List<UUID> ids = groups.containsKey(purpose) ? List.of() : idsByPurpose.getOrDefault(purpose, List.of());
            position.add(new PositionLine(
                    purpose,
                    balance,
                    wallets ? held : null,
                    wallets ? balance - held : null,
                    ids,
                    groups.get(purpose),
                    sum == null ? 0 : (int) sum[2]));
        }
        long assets = classes.get(AccountType.ASSET);
        long liabilities = classes.get(AccountType.LIABILITY);
        long equity = classes.get(AccountType.EQUITY);
        long income = classes.get(AccountType.INCOME);
        long expenses = classes.get(AccountType.EXPENSE);
        long right = liabilities + equity + income - expenses;
        Equation equation = new Equation(assets, liabilities, equity, income, expenses, assets, right, assets == right);
        long customerWallets = of(byPurpose, AccountPurpose.CUSTOMER_WALLETS);
        long merchantWallets = of(byPurpose, AccountPurpose.MERCHANT_WALLETS);
        long inTransit = of(byPurpose, AccountPurpose.PAYOUTS_IN_TRANSIT);
        long paymentsToReturn = of(byPurpose, AccountPurpose.INCOMING_PAYMENTS_TO_RETURN);
        long payoutsToReturn = of(byPurpose, AccountPurpose.PAYOUTS_TO_RETURN);
        long unidentified = of(byPurpose, AccountPurpose.UNIDENTIFIED_RAIL_FUNDS);
        long owed = customerWallets + merchantWallets + inTransit + paymentsToReturn + payoutsToReturn + unidentified;
        long rail = of(byPurpose, AccountPurpose.RAIL_CLEARING);
        long bank = of(byPurpose, AccountPurpose.PAYOUT_BANK);
        CustomerFunds funds = new CustomerFunds(
                customerWallets,
                merchantWallets,
                inTransit,
                paymentsToReturn,
                payoutsToReturn,
                unidentified,
                owed,
                rail,
                bank,
                rail + bank,
                rail + bank - owed);
        return new CurrencyBalance(currency, position, equation, funds);
    }

    private static long of(Map<AccountPurpose, long[]> byPurpose, AccountPurpose purpose) {
        long[] sum = byPurpose.get(purpose);
        return sum == null ? 0 : sum[0];
    }

    /** Every posting account's balance on its normal side (folded totals plus pending deltas) and what it holds. */
    private Map<UUID, Figures> figures(UUID organizationId) {
        Map<UUID, Figures> figures = new HashMap<>();
        jdbc.sql("""
                        SELECT b.account_id, b.held,
                               CASE b.normal_side WHEN 'debit' THEN (b.debits + coalesce(p.debits, 0)) - (b.credits + coalesce(p.credits, 0))
                                   ELSE (b.credits + coalesce(p.credits, 0)) - (b.debits + coalesce(p.debits, 0)) END AS balance
                        FROM ledger.balances b
                        LEFT JOIN (
                            SELECT d.account_id,
                                   sum(d.amount) FILTER (WHERE d.side = 'debit') AS debits,
                                   sum(d.amount) FILTER (WHERE d.side = 'credit') AS credits
                            FROM ledger.balance_deltas d JOIN ledger.balances x ON x.account_id = d.account_id
                            WHERE x.organization_id = :organizationId GROUP BY d.account_id) p ON p.account_id = b.account_id
                        WHERE b.organization_id = :organizationId""")
                .param("organizationId", organizationId)
                .query((rs, row) -> figures.put(
                        rs.getObject("account_id", UUID.class), new Figures(rs.getLong("balance"), rs.getLong("held"))))
                .list();
        return figures;
    }
}
