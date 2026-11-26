package com.iamcesarcuellar.ledger.accounts.internal;

import com.iamcesarcuellar.ledger.accounts.AccountKind;
import com.iamcesarcuellar.ledger.accounts.AccountOrigin;
import com.iamcesarcuellar.ledger.accounts.AccountPurpose;
import com.iamcesarcuellar.ledger.accounts.AccountStatus;
import com.iamcesarcuellar.ledger.accounts.AccountsProblems;
import com.iamcesarcuellar.ledger.accounts.BalanceConstraint;
import com.iamcesarcuellar.ledger.accounts.HolderKind;
import com.iamcesarcuellar.ledger.common.ids.Ids;
import com.iamcesarcuellar.ledger.identity.ActiveOrganization;
import com.iamcesarcuellar.ledger.identity.Permission;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Wallets of the active organization. A wallet is born with its ledger account, in one transaction,
 * and there is one wallet per holder and currency.
 */
@Service
public class WalletService {

    private final WalletRepository wallets;
    private final HolderRepository holders;
    private final AccountRepository accounts;
    private final ChartRepository charts;
    private final CurrencyRepository currencies;
    private final AccountsMetrics metrics;
    private final Clock clock;

    public WalletService(WalletRepository wallets, HolderRepository holders, AccountRepository accounts,
            ChartRepository charts, CurrencyRepository currencies, AccountsMetrics metrics, Clock clock) {
        this.wallets = wallets;
        this.holders = holders;
        this.accounts = accounts;
        this.charts = charts;
        this.currencies = currencies;
        this.metrics = metrics;
        this.clock = clock;
    }

    /** A wallet to create. The holder is found by its external reference, or created with this kind and name. */
    public record NewWallet(HolderKind holderKind, String holderName, String externalReference, String currency) {
    }

    /** A page of wallets and, when more remain, the identifier the next page starts after. */
    public record WalletPage(List<WalletView> items, UUID nextAfter) {
    }

    @Transactional(readOnly = true)
    public WalletPage list(ActiveOrganization active, WalletFilter filter, UUID after, int limit) {
        active.require(Permission.WALLETS_VIEW);
        List<WalletView> rows = wallets.page(active.organizationId(), filter, after, limit + 1);
        if (rows.size() <= limit) {
            return new WalletPage(rows, null);
        }
        List<WalletView> items = List.copyOf(rows.subList(0, limit));
        return new WalletPage(items, items.getLast().id());
    }

    @Transactional(readOnly = true)
    public WalletView get(ActiveOrganization active, UUID walletId) {
        active.require(Permission.WALLETS_VIEW);
        return wallets.find(active.organizationId(), walletId).orElseThrow(AccountsProblems::walletNotFound);
    }

    /**
     * Creates the wallet and its account: a posting liability under the holder's wallet group, which
     * may not go below zero. The organization's wallet counter is taken first, so concurrent requests
     * for the same wallet run one after another and the second one finds the first.
     */
    @Transactional
    public WalletView create(ActiveOrganization active, NewWallet request) {
        active.require(Permission.WALLETS_MANAGE);
        UUID organizationId = active.organizationId();
        String currency = request.currency().strip().toUpperCase(Locale.ROOT);
        if (!currencies.exists(currency)) {
            throw AccountsProblems.currencyNotSupported(currency);
        }
        Instant now = clock.instant();
        long number = charts.nextWalletNumber(organizationId, now)
                .orElseThrow(() -> new IllegalStateException("Organization " + organizationId + " has no chart"));
        String reference = request.externalReference().strip();
        HolderView holder = holders.findByReference(organizationId, reference).orElse(null);
        if (holder == null) {
            holder = new HolderView(Ids.newId(), request.holderKind(), request.holderName().strip(), reference);
            holders.insert(organizationId, holder, now);
        } else {
            if (holder.kind() != request.holderKind()) {
                throw AccountsProblems.holderKindMismatch(holder.kind());
            }
            Optional<UUID> existing = wallets.findIdByHolderAndCurrency(holder.id(), currency);
            if (existing.isPresent()) {
                throw AccountsProblems.walletAlreadyExists(existing.get());
            }
        }
        AccountPurpose groupPurpose = holder.kind() == HolderKind.CUSTOMER
                ? AccountPurpose.CUSTOMER_WALLETS : AccountPurpose.MERCHANT_WALLETS;
        AccountView group = accounts.findGroup(organizationId, groupPurpose)
                .orElseThrow(() -> new IllegalStateException("The chart has no " + groupPurpose.code() + " group"));
        UUID accountId = Ids.newId();
        String code = group.code() + "." + String.format(Locale.ROOT, "%07d", number);
        accounts.insert(new NewAccount(accountId, organizationId, code, holder.name(), group.type(), AccountKind.POSTING,
                currency, group.id(), BalanceConstraint.NON_NEGATIVE, AccountOrigin.WALLET, null), now);
        UUID walletId = Ids.newId();
        wallets.insert(walletId, organizationId, holder.id(), currency, accountId, now);
        metrics.accountsCreated(AccountOrigin.WALLET, 1);
        metrics.walletCreated(holder.kind(), currency);
        return wallets.find(organizationId, walletId).orElseThrow();
    }

    /** Closes the wallet's account. Closing a closed wallet changes nothing. */
    @Transactional
    public WalletView close(ActiveOrganization active, UUID walletId) {
        return changeStatus(active, walletId, AccountStatus.CLOSED);
    }

    /** Reopens the wallet's account. Its wallet group is a system account, which is always active. */
    @Transactional
    public WalletView reopen(ActiveOrganization active, UUID walletId) {
        return changeStatus(active, walletId, AccountStatus.ACTIVE);
    }

    private WalletView changeStatus(ActiveOrganization active, UUID walletId, AccountStatus status) {
        active.require(Permission.WALLETS_MANAGE);
        UUID organizationId = active.organizationId();
        WalletView wallet = wallets.find(organizationId, walletId).orElseThrow(AccountsProblems::walletNotFound);
        AccountView account = accounts.lockForUpdate(organizationId, wallet.account().id()).orElseThrow();
        if (account.status() != status) {
            accounts.changeStatus(account.id(), status, clock.instant());
        }
        return wallets.find(organizationId, walletId).orElseThrow();
    }
}
