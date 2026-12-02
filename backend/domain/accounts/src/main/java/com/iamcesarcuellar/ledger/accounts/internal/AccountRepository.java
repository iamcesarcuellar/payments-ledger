package com.iamcesarcuellar.ledger.accounts.internal;

import com.iamcesarcuellar.ledger.accounts.AccountKind;
import com.iamcesarcuellar.ledger.accounts.AccountOrigin;
import com.iamcesarcuellar.ledger.accounts.AccountPurpose;
import com.iamcesarcuellar.ledger.accounts.AccountStatus;
import com.iamcesarcuellar.ledger.accounts.AccountType;
import com.iamcesarcuellar.ledger.accounts.BalanceConstraint;
import com.iamcesarcuellar.ledger.accounts.NormalSide;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Accounts, in explicit SQL. Every query is scoped to one organization. Locks follow one order: a
 * parent before its child, so that creating, closing and reopening accounts never deadlock.
 */
@Repository
public class AccountRepository {

    private static final List<String> COLUMNS = List.of(
            "id",
            "code",
            "name",
            "type",
            "normal_side",
            "kind",
            "currency",
            "parent_id",
            "balance_constraint",
            "origin",
            "purpose",
            "status",
            "created_at",
            "closed_at");
    private static final String ACCOUNT_COLUMNS = columns("a", "");
    private static final String SELECT = "SELECT " + ACCOUNT_COLUMNS + " FROM accounts.accounts a";
    private static final RowMapper<AccountView> MAPPER = (rs, row) -> read(rs, "");

    private final JdbcClient jdbc;

    public AccountRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** The account columns of {@code table}, each aliased with {@code prefix}, for queries that join accounts. */
    static String columns(String table, String prefix) {
        return COLUMNS.stream()
                .map(column -> table + "." + column + " AS " + prefix + column)
                .collect(Collectors.joining(", "));
    }

    static AccountView read(ResultSet rs, String prefix) throws SQLException {
        String purpose = rs.getString(prefix + "purpose");
        return new AccountView(
                rs.getObject(prefix + "id", UUID.class),
                rs.getString(prefix + "code"),
                rs.getString(prefix + "name"),
                AccountType.fromCode(rs.getString(prefix + "type")),
                NormalSide.fromCode(rs.getString(prefix + "normal_side")),
                AccountKind.fromCode(rs.getString(prefix + "kind")),
                rs.getString(prefix + "currency"),
                rs.getObject(prefix + "parent_id", UUID.class),
                BalanceConstraint.fromCode(rs.getString(prefix + "balance_constraint")),
                AccountOrigin.fromCode(rs.getString(prefix + "origin")),
                purpose == null ? null : AccountPurpose.fromCode(purpose),
                AccountStatus.fromCode(rs.getString(prefix + "status")),
                Sql.instant(rs, prefix + "created_at"),
                Sql.instant(rs, prefix + "closed_at"));
    }

    public Optional<AccountView> find(UUID organizationId, UUID accountId) {
        return byId(organizationId, accountId, "");
    }

    /** Locks the account until the transaction ends, before it is renamed, closed or reopened. */
    public Optional<AccountView> lockForUpdate(UUID organizationId, UUID accountId) {
        return byId(organizationId, accountId, " FOR UPDATE");
    }

    /** Keeps a parent from being closed while a child is created or reopened under it. */
    public Optional<AccountView> lockForShare(UUID organizationId, UUID accountId) {
        return byId(organizationId, accountId, " FOR SHARE");
    }

    private Optional<AccountView> byId(UUID organizationId, UUID accountId, String lock) {
        return jdbc.sql(SELECT + " WHERE a.organization_id = :organizationId AND a.id = :id" + lock)
                .param("organizationId", organizationId)
                .param("id", accountId)
                .query(MAPPER)
                .optional();
    }

    /** An account and, when it is a wallet's account, the wallet's identifier. */
    public record AccountWithWallet(AccountView account, UUID walletId) {}

    /** The organization's accounts with these identifiers, each with its wallet if it has one, in no particular order. */
    public List<AccountWithWallet> findAll(UUID organizationId, Collection<UUID> accountIds) {
        if (accountIds.isEmpty()) {
            return List.of();
        }
        return jdbc.sql("SELECT " + ACCOUNT_COLUMNS + ", w.id AS wallet_id FROM accounts.accounts a"
                        + " LEFT JOIN accounts.wallets w ON w.account_id = a.id"
                        + " WHERE a.organization_id = :organizationId AND a.id IN (:ids)")
                .param("organizationId", organizationId)
                .param("ids", List.copyOf(accountIds))
                .query((rs, row) -> new AccountWithWallet(read(rs, ""), rs.getObject("wallet_id", UUID.class)))
                .list();
    }

    /** Every group and every posting account in {@code currency}, wallets' accounts included, ordered by code. */
    public List<AccountWithWallet> chartIn(UUID organizationId, String currency) {
        return jdbc.sql("SELECT " + ACCOUNT_COLUMNS + ", w.id AS wallet_id FROM accounts.accounts a"
                        + " LEFT JOIN accounts.wallets w ON w.account_id = a.id"
                        + " WHERE a.organization_id = :organizationId AND (a.currency IS NULL OR a.currency = :currency)"
                        + " ORDER BY a.code")
                .param("organizationId", organizationId)
                .param("currency", currency)
                .query((rs, row) -> new AccountWithWallet(read(rs, ""), rs.getObject("wallet_id", UUID.class)))
                .list();
    }

    /** The chart of accounts without the wallet accounts, ordered by code. */
    public List<AccountView> chart(UUID organizationId) {
        return jdbc.sql(SELECT + " WHERE a.organization_id = :organizationId AND a.origin <> 'wallet' ORDER BY a.code")
                .param("organizationId", organizationId)
                .query(MAPPER)
                .list();
    }

    public Optional<AccountView> findGroup(UUID organizationId, AccountPurpose purpose) {
        return jdbc.sql(SELECT
                        + " WHERE a.organization_id = :organizationId AND a.purpose = :purpose AND a.currency IS NULL")
                .param("organizationId", organizationId)
                .param("purpose", purpose.code())
                .query(MAPPER)
                .optional();
    }

    public Optional<AccountView> findPosting(UUID organizationId, AccountPurpose purpose, String currency) {
        return jdbc.sql(
                        SELECT
                                + " WHERE a.organization_id = :organizationId AND a.purpose = :purpose AND a.currency = :currency")
                .param("organizationId", organizationId)
                .param("purpose", purpose.code())
                .param("currency", currency)
                .query(MAPPER)
                .optional();
    }

    /** The organization's system accounts, keyed by {@link StarterChart#key(AccountPurpose, String)}. */
    public Map<String, UUID> systemAccountIds(UUID organizationId) {
        Map<String, UUID> ids = new HashMap<>();
        jdbc.sql(
                        "SELECT id, purpose, currency FROM accounts.accounts WHERE organization_id = :organizationId AND origin = 'system'")
                .param("organizationId", organizationId)
                .query((RowCallbackHandler) rs -> ids.put(
                        StarterChart.key(AccountPurpose.fromCode(rs.getString("purpose")), rs.getString("currency")),
                        rs.getObject("id", UUID.class)));
        return ids;
    }

    public boolean codeExists(UUID organizationId, String code) {
        return jdbc.sql(
                        "SELECT EXISTS (SELECT 1 FROM accounts.accounts WHERE organization_id = :organizationId AND code = :code)")
                .param("organizationId", organizationId)
                .param("code", code)
                .query(Boolean.class)
                .single();
    }

    public boolean hasActiveChildren(UUID accountId) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM accounts.accounts WHERE parent_id = :id AND status = 'active')")
                .param("id", accountId)
                .query(Boolean.class)
                .single();
    }

    public void insert(NewAccount account, Instant now) {
        jdbc.sql("""
                        INSERT INTO accounts.accounts (id, organization_id, code, name, type, kind, currency, parent_id,
                            balance_constraint, origin, purpose, status, created_at, updated_at)
                        VALUES (:id, :organizationId, :code, :name, :type, :kind, :currency, :parentId,
                            :balanceConstraint, :origin, :purpose, 'active', :now, :now)""")
                .param("id", account.id())
                .param("organizationId", account.organizationId())
                .param("code", account.code())
                .param("name", account.name())
                .param("type", account.type().code())
                .param("kind", account.kind().code())
                .param("currency", account.currency(), Types.VARCHAR)
                .param("parentId", account.parentId(), Types.OTHER)
                .param("balanceConstraint", account.balanceConstraint().code())
                .param("origin", account.origin().code())
                .param(
                        "purpose",
                        account.purpose() == null ? null : account.purpose().code(),
                        Types.VARCHAR)
                .param("now", Sql.timestamp(now))
                .update();
    }

    public void rename(UUID accountId, String name, Instant now) {
        jdbc.sql("UPDATE accounts.accounts SET name = :name, updated_at = :now WHERE id = :id")
                .param("id", accountId)
                .param("name", name)
                .param("now", Sql.timestamp(now))
                .update();
    }

    public void changeStatus(UUID accountId, AccountStatus status, Instant now) {
        jdbc.sql(
                        "UPDATE accounts.accounts SET status = :status, closed_at = :closedAt, updated_at = :now WHERE id = :id")
                .param("id", accountId)
                .param("status", status.code())
                .param(
                        "closedAt",
                        status == AccountStatus.CLOSED ? Sql.timestamp(now) : null,
                        Types.TIMESTAMP_WITH_TIMEZONE)
                .param("now", Sql.timestamp(now))
                .update();
    }
}
