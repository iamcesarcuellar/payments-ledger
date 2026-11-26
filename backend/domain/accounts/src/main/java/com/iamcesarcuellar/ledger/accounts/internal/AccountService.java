package com.iamcesarcuellar.ledger.accounts.internal;

import com.iamcesarcuellar.ledger.accounts.AccountKind;
import com.iamcesarcuellar.ledger.accounts.AccountOrigin;
import com.iamcesarcuellar.ledger.accounts.AccountStatus;
import com.iamcesarcuellar.ledger.accounts.AccountsProblems;
import com.iamcesarcuellar.ledger.accounts.BalanceConstraint;
import com.iamcesarcuellar.ledger.accounts.internal.CurrencyRepository.CurrencyView;
import com.iamcesarcuellar.ledger.common.ids.Ids;
import com.iamcesarcuellar.ledger.common.problem.CommonProblems;
import com.iamcesarcuellar.ledger.common.problem.InvalidField;
import com.iamcesarcuellar.ledger.identity.ActiveOrganization;
import com.iamcesarcuellar.ledger.identity.Permission;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The chart of accounts of the active organization. Members create their own accounts under the
 * groups of the chart; system accounts and wallet accounts are not changed here.
 */
@Service
public class AccountService {

    private static final Pattern SEGMENT = Pattern.compile("[0-9A-Z]{1,12}");

    private final AccountRepository accounts;
    private final CurrencyRepository currencies;
    private final WalletRepository wallets;
    private final AccountsMetrics metrics;
    private final Clock clock;

    public AccountService(AccountRepository accounts, CurrencyRepository currencies, WalletRepository wallets,
            AccountsMetrics metrics, Clock clock) {
        this.accounts = accounts;
        this.currencies = currencies;
        this.wallets = wallets;
        this.metrics = metrics;
        this.clock = clock;
    }

    /** An account to create under a group. Its type is its parent's. */
    public record CustomAccount(UUID parentId, String code, String name, AccountKind kind, String currency,
            BalanceConstraint balanceConstraint) {
    }

    @Transactional(readOnly = true)
    public List<CurrencyView> currencies(ActiveOrganization active) {
        active.require(Permission.ACCOUNTS_VIEW);
        return currencies.list();
    }

    @Transactional(readOnly = true)
    public List<AccountView> chart(ActiveOrganization active) {
        active.require(Permission.ACCOUNTS_VIEW);
        return accounts.chart(active.organizationId());
    }

    @Transactional(readOnly = true)
    public AccountView get(ActiveOrganization active, UUID accountId) {
        active.require(Permission.ACCOUNTS_VIEW);
        return accounts.find(active.organizationId(), accountId).orElseThrow(AccountsProblems::accountNotFound);
    }

    @Transactional
    public AccountView create(ActiveOrganization active, CustomAccount request) {
        active.require(Permission.ACCOUNTS_MANAGE);
        UUID organizationId = active.organizationId();
        AccountView parent = accounts.lockForShare(organizationId, request.parentId())
                .orElseThrow(AccountsProblems::parentAccountNotFound);
        if (!parent.isGroup()) {
            throw AccountsProblems.parentNotAGroup();
        }
        if (parent.holdsWallets()) {
            throw AccountsProblems.parentReservedForWallets();
        }
        if (!parent.isActive()) {
            throw AccountsProblems.parentAccountClosed();
        }
        String code = request.code().strip().toUpperCase(Locale.ROOT);
        String currency = blankToNull(request.currency());
        BalanceConstraint constraint = request.balanceConstraint() == null ? BalanceConstraint.NONE : request.balanceConstraint();
        validate(parent, code, request.kind(), currency, constraint);
        if (currency != null && !currencies.exists(currency)) {
            throw AccountsProblems.currencyNotSupported(currency);
        }
        if (accounts.codeExists(organizationId, code)) {
            throw AccountsProblems.accountCodeTaken(code);
        }
        UUID id = Ids.newId();
        try {
            accounts.insert(new NewAccount(id, organizationId, code, request.name().strip(), parent.type(), request.kind(),
                    currency, parent.id(), constraint, AccountOrigin.CUSTOM, null), clock.instant());
        } catch (DuplicateKeyException sameCodeAtTheSameTime) {
            throw AccountsProblems.accountCodeTaken(code);
        }
        metrics.accountsCreated(AccountOrigin.CUSTOM, 1);
        return accounts.find(organizationId, id).orElseThrow();
    }

    @Transactional
    public AccountView rename(ActiveOrganization active, UUID accountId, String name) {
        active.require(Permission.ACCOUNTS_MANAGE);
        AccountView account = editable(active, accounts.lockForUpdate(active.organizationId(), accountId));
        accounts.rename(account.id(), name.strip(), clock.instant());
        return accounts.find(active.organizationId(), accountId).orElseThrow();
    }

    /** Closing a closed account changes nothing. A group closes only once every account inside it is closed. */
    @Transactional
    public AccountView close(ActiveOrganization active, UUID accountId) {
        active.require(Permission.ACCOUNTS_MANAGE);
        AccountView account = editable(active, accounts.lockForUpdate(active.organizationId(), accountId));
        if (account.isActive()) {
            if (account.isGroup() && accounts.hasActiveChildren(account.id())) {
                throw AccountsProblems.accountHasActiveChildren();
            }
            accounts.changeStatus(account.id(), AccountStatus.CLOSED, clock.instant());
        }
        return accounts.find(active.organizationId(), accountId).orElseThrow();
    }

    /** Reopening an active account changes nothing. An account reopens only inside an active parent. */
    @Transactional
    public AccountView reopen(ActiveOrganization active, UUID accountId) {
        active.require(Permission.ACCOUNTS_MANAGE);
        UUID organizationId = active.organizationId();
        AccountView current = editable(active, accounts.find(organizationId, accountId));
        // Parent before child: the parent cannot close while this account comes back.
        AccountView parent = accounts.lockForShare(organizationId, current.parentId()).orElseThrow();
        AccountView account = accounts.lockForUpdate(organizationId, accountId).orElseThrow();
        if (!account.isActive()) {
            if (!parent.isActive()) {
                throw AccountsProblems.parentAccountClosed();
            }
            accounts.changeStatus(account.id(), AccountStatus.ACTIVE, clock.instant());
        }
        return accounts.find(organizationId, accountId).orElseThrow();
    }

    private AccountView editable(ActiveOrganization active, Optional<AccountView> found) {
        AccountView account = found.orElseThrow(AccountsProblems::accountNotFound);
        if (account.origin() == AccountOrigin.SYSTEM) {
            throw AccountsProblems.systemAccountLocked();
        }
        if (account.origin() == AccountOrigin.WALLET) {
            throw AccountsProblems.walletAccountLocked(
                    wallets.findIdByAccount(active.organizationId(), account.id()).orElse(null));
        }
        return account;
    }

    private static void validate(AccountView parent, String code, AccountKind kind, String currency,
            BalanceConstraint constraint) {
        List<InvalidField> errors = new ArrayList<>();
        String prefix = parent.code() + ".";
        if (!code.startsWith(prefix) || !SEGMENT.matcher(code.substring(prefix.length())).matches()) {
            errors.add(new InvalidField("#/code", "ParentPrefix", "The code must be the parent's code, a dot and "
                    + "1 to 12 letters or digits, such as " + prefix + "01."));
        }
        if (kind == AccountKind.POSTING && currency == null) {
            errors.add(new InvalidField("#/currency", "NotNull", "A posting account needs a currency."));
        }
        if (kind == AccountKind.GROUP && currency != null) {
            errors.add(new InvalidField("#/currency", "Null", "A group has no currency: the accounts inside it do."));
        }
        if (kind == AccountKind.GROUP && constraint != BalanceConstraint.NONE) {
            errors.add(new InvalidField("#/balanceConstraint", "Null", "Only posting accounts carry a balance constraint."));
        }
        if (!errors.isEmpty()) {
            throw CommonProblems.invalidRequest(errors);
        }
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip().toUpperCase(Locale.ROOT);
    }
}
