package com.iamcesarcuellar.ledger.ledger.internal;

import com.iamcesarcuellar.ledger.accounts.Balance;
import com.iamcesarcuellar.ledger.accounts.CurrencyBalance;
import com.iamcesarcuellar.ledger.accounts.PostingAccountOpened;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * The balances of posting accounts, in explicit SQL. A balance read adds the folded totals and the
 * deltas still pending in one statement, so it is exact whether or not the folding job has run; what is
 * held is never folded, as it only changes in place. Every lock here follows the order of ADR 31.
 */
@Repository
public class BalanceRepository {

    /**
     * What a posting locked: the balances it updates in place (accounts that may not go negative,
     * locked exclusively) and those of closable accounts it only leaves deltas on (key-share locked,
     * which entries never wait for). System accounts are never locked: they never close.
     */
    record PostingLocks(Set<UUID> inPlace, Set<UUID> keyShared) {
    }

    /** Folded totals plus pending deltas, on each account's normal side, and what is held. */
    private static final String CURRENT = """
            SELECT b.account_id, b.normal_side, b.held,
                   b.debits + coalesce(p.debits, 0) AS debits, b.credits + coalesce(p.credits, 0) AS credits
            FROM ledger.balances b
            LEFT JOIN LATERAL (
                SELECT sum(d.amount) FILTER (WHERE d.side = 'debit') AS debits,
                       sum(d.amount) FILTER (WHERE d.side = 'credit') AS credits
                FROM ledger.balance_deltas d WHERE d.account_id = b.account_id) p ON true
            """;

    private final JdbcClient jdbc;

    public BalanceRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** The balance row of a new posting account, at zero, written in the transaction that opens the account. */
    public void open(PostingAccountOpened account) {
        jdbc.sql("""
                        INSERT INTO ledger.balances (account_id, organization_id, currency, account_origin, parent_id,
                            normal_side, balance_constraint, created_at, updated_at)
                        VALUES (:accountId, :organizationId, :currency, :origin, :parentId, :normalSide, :constraint,
                            :now, :now)""")
                .param("accountId", account.accountId())
                .param("organizationId", account.organizationId())
                .param("currency", account.currency())
                .param("origin", account.origin().code())
                .param("parentId", account.parentId())
                .param("normalSide", account.normalSide().code())
                .param("constraint", account.balanceConstraint().code())
                .param("now", LedgerSql.timestamp(account.openedAt()))
                .update();
    }

    /**
     * Locks exclusively, in account order, the balances of these accounts that may not go negative (the
     * ones updated in place) and returns which they are. Every other balance is left alone.
     */
    Set<UUID> lockInPlace(UUID organizationId, Collection<UUID> accountIds) {
        return new HashSet<>(jdbc.sql("""
                        SELECT account_id FROM ledger.balances
                        WHERE organization_id = :organizationId AND account_id IN (:ids) AND balance_constraint = 'non_negative'
                        ORDER BY account_id FOR NO KEY UPDATE""")
                .param("organizationId", organizationId)
                .param("ids", List.copyOf(accountIds))
                .query(UUID.class)
                .list());
    }

    /**
     * Takes the locks of an entry, each set in account order: first the balances that the entry updates
     * in place, then the closable balances it leaves deltas on.
     */
    PostingLocks lockForPosting(UUID organizationId, Collection<UUID> accountIds) {
        Set<UUID> inPlace = lockInPlace(organizationId, accountIds);
        List<UUID> keyShared = jdbc.sql("""
                        SELECT account_id FROM ledger.balances
                        WHERE organization_id = :organizationId AND account_id IN (:ids) AND balance_constraint = 'none'
                            AND account_origin <> 'system'
                        ORDER BY account_id FOR KEY SHARE""")
                .param("organizationId", organizationId)
                .param("ids", List.copyOf(accountIds))
                .query(UUID.class)
                .list();
        return new PostingLocks(inPlace, new HashSet<>(keyShared));
    }

    /**
     * Moves a balance updated in place: adds an entry's debits and credits and changes what is held, in one
     * statement. The row is already locked; the database refuses an available balance below zero
     * (balances_available_non_negative), a total past the limit (balances_turnover_limit) and a held amount
     * out of range (balances_held_range).
     */
    void addInPlace(UUID accountId, long debits, long credits, long held, Instant now) {
        jdbc.sql("""
                        UPDATE ledger.balances
                        SET debits = debits + :debits, credits = credits + :credits, held = held + :held, updated_at = :now
                        WHERE account_id = :accountId""")
                .param("accountId", accountId)
                .param("debits", debits)
                .param("credits", credits)
                .param("held", held)
                .param("now", LedgerSql.timestamp(now))
                .update();
    }

    /** The current balance of each of these posting accounts of the organization. */
    Map<UUID, Balance> current(UUID organizationId, Collection<UUID> accountIds) {
        Map<UUID, Balance> found = new HashMap<>();
        if (accountIds.isEmpty()) {
            return found;
        }
        jdbc.sql(CURRENT + "WHERE b.organization_id = :organizationId AND b.account_id IN (:ids)")
                .param("organizationId", organizationId)
                .param("ids", List.copyOf(accountIds))
                .query((RowCallbackHandler) rs -> found.put(rs.getObject("account_id", UUID.class), balance(rs)));
        return found;
    }

    /**
     * What the posting accounts directly under each group hold, per currency, on the group's normal
     * side (children share their group's type), and what holds set aside of it. It reads every balance
     * of the organization.
     */
    Map<UUID, List<CurrencyBalance>> totalsByParent(UUID organizationId) {
        Map<UUID, List<CurrencyBalance>> totals = new HashMap<>();
        jdbc.sql("""
                        SELECT b.parent_id, b.currency,
                               sum(CASE b.normal_side
                                       WHEN 'debit' THEN (b.debits + coalesce(p.debits, 0)) - (b.credits + coalesce(p.credits, 0))
                                       ELSE (b.credits + coalesce(p.credits, 0)) - (b.debits + coalesce(p.debits, 0)) END) AS balance,
                               sum(b.held) AS held
                        FROM ledger.balances b
                        LEFT JOIN LATERAL (
                            SELECT sum(d.amount) FILTER (WHERE d.side = 'debit') AS debits,
                                   sum(d.amount) FILTER (WHERE d.side = 'credit') AS credits
                            FROM ledger.balance_deltas d WHERE d.account_id = b.account_id) p ON true
                        WHERE b.organization_id = :organizationId
                        GROUP BY b.parent_id, b.currency
                        ORDER BY b.currency""")
                .param("organizationId", organizationId)
                .query((RowCallbackHandler) rs -> totals
                        .computeIfAbsent(rs.getObject("parent_id", UUID.class), parent -> new ArrayList<>())
                        .add(new CurrencyBalance(rs.getString("currency"), rs.getLong("balance"), rs.getLong("held"))));
        return totals;
    }

    /**
     * Locks the balance exclusively, then reads it in a statement of its own: every entry and hold that
     * held the row has committed by then, and no other can start until this transaction ends.
     */
    Balance lockForClosing(UUID organizationId, UUID accountId) {
        boolean exists = jdbc.sql("""
                        SELECT account_id FROM ledger.balances
                        WHERE organization_id = :organizationId AND account_id = :accountId FOR UPDATE""")
                .param("organizationId", organizationId)
                .param("accountId", accountId)
                .query(UUID.class)
                .optional()
                .isPresent();
        if (!exists) {
            return Balance.ZERO;
        }
        return current(organizationId, List.of(accountId)).getOrDefault(accountId, Balance.ZERO);
    }

    private static Balance balance(ResultSet rs) throws SQLException {
        long debits = rs.getLong("debits");
        long credits = rs.getLong("credits");
        long balance = "debit".equals(rs.getString("normal_side"))
                ? Math.subtractExact(debits, credits) : Math.subtractExact(credits, debits);
        return new Balance(debits, credits, balance, rs.getLong("held"));
    }
}
