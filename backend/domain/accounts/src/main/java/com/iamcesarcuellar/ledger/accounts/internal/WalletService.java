package com.iamcesarcuellar.ledger.accounts.internal;

import com.iamcesarcuellar.ledger.accounts.AccountBalances;
import com.iamcesarcuellar.ledger.accounts.AccountKind;
import com.iamcesarcuellar.ledger.accounts.AccountOrigin;
import com.iamcesarcuellar.ledger.accounts.AccountPurpose;
import com.iamcesarcuellar.ledger.accounts.AccountStatus;
import com.iamcesarcuellar.ledger.accounts.AccountsProblems;
import com.iamcesarcuellar.ledger.accounts.Balance;
import com.iamcesarcuellar.ledger.accounts.BalanceConstraint;
import com.iamcesarcuellar.ledger.accounts.HolderDocument;
import com.iamcesarcuellar.ledger.accounts.HolderKind;
import com.iamcesarcuellar.ledger.common.database.DatabaseRefusals;
import com.iamcesarcuellar.ledger.common.ids.Ids;
import com.iamcesarcuellar.ledger.identity.ActiveOrganization;
import com.iamcesarcuellar.ledger.identity.Permission;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Wallets of the active organization. A wallet is born with its ledger account, in one transaction,
 * and there is one wallet per holder and currency. Its balance is its account's, kept by the ledger.
 */
@Service
public class WalletService {

    /** The unique index of the documents of an organization's holders. */
    static final String DOCUMENT_KEY = "holders_document_unique";

    private final WalletRepository wallets;
    private final HolderRepository holders;
    private final AccountRepository accounts;
    private final AccountOpener opener;
    private final ChartRepository charts;
    private final CurrencyRepository currencies;
    private final AccountBalances balances;
    private final AccountsMetrics metrics;
    private final Clock clock;

    public WalletService(
            WalletRepository wallets,
            HolderRepository holders,
            AccountRepository accounts,
            AccountOpener opener,
            ChartRepository charts,
            CurrencyRepository currencies,
            AccountBalances balances,
            AccountsMetrics metrics,
            Clock clock) {
        this.wallets = wallets;
        this.holders = holders;
        this.accounts = accounts;
        this.opener = opener;
        this.charts = charts;
        this.currencies = currencies;
        this.balances = balances;
        this.metrics = metrics;
        this.clock = clock;
    }

    /**
     * A wallet to create. The holder is found by its external reference, or created with this kind, name and
     * document (optional); the name and the document of an existing holder are left as they are.
     */
    public record NewWallet(
            HolderKind holderKind,
            String holderName,
            String externalReference,
            String currency,
            HolderDocument document) {}

    /** A wallet and its balance; the balance is empty when the caller may not see balances. */
    public record WalletWithBalance(WalletView wallet, Balance balance) {}

    /** A page of wallets and, when more remain, the identifier the next page starts after. */
    public record WalletPage(List<WalletWithBalance> items, UUID nextAfter) {}

    @Transactional(readOnly = true)
    public WalletPage list(ActiveOrganization active, WalletFilter filter, UUID after, int limit) {
        active.require(Permission.WALLETS_VIEW);
        List<WalletView> rows = wallets.page(active.organizationId(), filter, after, limit + 1);
        List<WalletView> items = rows.size() <= limit ? rows : List.copyOf(rows.subList(0, limit));
        UUID nextAfter = rows.size() <= limit ? null : items.getLast().id();
        return new WalletPage(withBalances(active, items), nextAfter);
    }

    @Transactional(readOnly = true)
    public WalletWithBalance get(ActiveOrganization active, UUID walletId) {
        active.require(Permission.WALLETS_VIEW);
        return describe(
                active, wallets.find(active.organizationId(), walletId).orElseThrow(AccountsProblems::walletNotFound));
    }

    /**
     * Creates the wallet and its account: a posting liability under the holder's wallet group, which
     * may not go below zero. The organization's wallet counter is taken first, so concurrent requests
     * for the same wallet run one after another and the second one finds the first.
     */
    @Transactional
    public WalletWithBalance create(ActiveOrganization active, NewWallet request) {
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
            if (request.document() != null
                    && holders.findIdByDocument(organizationId, request.document())
                            .isPresent()) {
                throw AccountsProblems.holderDocumentTaken();
            }
            holder = new HolderView(
                    Ids.newId(), request.holderKind(), request.holderName().strip(), reference, request.document());
            try {
                holders.insert(organizationId, holder, now);
            } catch (DuplicateKeyException refused) {
                throw documentTakenOr(refused);
            }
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
                ? AccountPurpose.CUSTOMER_WALLETS
                : AccountPurpose.MERCHANT_WALLETS;
        AccountView group = accounts.findGroup(organizationId, groupPurpose)
                .orElseThrow(() -> new IllegalStateException("The chart has no " + groupPurpose.code() + " group"));
        UUID accountId = Ids.newId();
        String code = group.code() + "." + String.format(Locale.ROOT, "%07d", number);
        opener.open(
                new NewAccount(
                        accountId,
                        organizationId,
                        code,
                        holder.name(),
                        group.type(),
                        AccountKind.POSTING,
                        currency,
                        group.id(),
                        BalanceConstraint.NON_NEGATIVE,
                        AccountOrigin.WALLET,
                        null),
                now);
        UUID walletId = Ids.newId();
        wallets.insert(walletId, organizationId, holder.id(), currency, accountId, now);
        metrics.accountsCreated(AccountOrigin.WALLET, 1);
        metrics.walletCreated(holder.kind(), currency);
        return describe(active, wallets.find(organizationId, walletId).orElseThrow());
    }

    /**
     * Gives the wallet's holder its identity document, once: giving the same document again changes nothing,
     * another one is refused, and so is a document another holder of the organization has. The holder's row is
     * locked first, so two requests run one after the other; nothing else is locked.
     */
    @Transactional
    public WalletWithBalance setHolderDocument(ActiveOrganization active, UUID walletId, HolderDocument document) {
        active.require(Permission.WALLETS_MANAGE);
        UUID organizationId = active.organizationId();
        WalletView wallet = wallets.find(organizationId, walletId).orElseThrow(AccountsProblems::walletNotFound);
        HolderView holder =
                holders.lockForUpdate(organizationId, wallet.holder().id()).orElseThrow();
        if (holder.document() != null) {
            if (!holder.document().equals(document)) {
                throw AccountsProblems.holderDocumentAlreadySet(holder.document());
            }
            return describe(active, wallet);
        }
        Optional<UUID> other = holders.findIdByDocument(organizationId, document);
        if (other.isPresent()) {
            throw AccountsProblems.holderDocumentTaken();
        }
        try {
            holders.setDocument(holder.id(), document, clock.instant());
        } catch (DuplicateKeyException refused) {
            throw documentTakenOr(refused);
        }
        return describe(active, wallets.find(organizationId, walletId).orElseThrow());
    }

    /**
     * Closes the wallet's account, only at a zero balance. Closing a closed wallet changes nothing. The
     * account's row is locked first, then its balance in the ledger (ADR 44). Its payment keys stay: a payment
     * to a closed wallet is refused.
     */
    @Transactional
    public WalletWithBalance close(ActiveOrganization active, UUID walletId) {
        return changeStatus(active, walletId, AccountStatus.CLOSED);
    }

    /** Reopens the wallet's account. Its wallet group is a system account, which is always active. */
    @Transactional
    public WalletWithBalance reopen(ActiveOrganization active, UUID walletId) {
        return changeStatus(active, walletId, AccountStatus.ACTIVE);
    }

    private WalletWithBalance changeStatus(ActiveOrganization active, UUID walletId, AccountStatus status) {
        active.require(Permission.WALLETS_MANAGE);
        UUID organizationId = active.organizationId();
        WalletView wallet = wallets.find(organizationId, walletId).orElseThrow(AccountsProblems::walletNotFound);
        AccountView account =
                accounts.lockForUpdate(organizationId, wallet.account().id()).orElseThrow();
        if (account.status() != status) {
            if (status == AccountStatus.CLOSED) {
                Balance balance = balances.lockForClosing(organizationId, account.id());
                if (!balance.isZero()) {
                    throw AccountsProblems.accountHasBalance(account.id(), account.currency(), balance.balance());
                }
            }
            accounts.changeStatus(account.id(), status, clock.instant());
        }
        return describe(active, wallets.find(organizationId, walletId).orElseThrow());
    }

    private WalletWithBalance describe(ActiveOrganization active, WalletView wallet) {
        return withBalances(active, List.of(wallet)).getFirst();
    }

    private List<WalletWithBalance> withBalances(ActiveOrganization active, List<WalletView> items) {
        if (!active.can(Permission.ENTRIES_VIEW)) {
            return items.stream()
                    .map(wallet -> new WalletWithBalance(wallet, null))
                    .toList();
        }
        Map<UUID, Balance> found = balances.of(
                active.organizationId(),
                items.stream().map(wallet -> wallet.account().id()).toList());
        return items.stream()
                .map(wallet -> new WalletWithBalance(
                        wallet, found.getOrDefault(wallet.account().id(), Balance.ZERO)))
                .toList();
    }

    /**
     * Another holder took the document at the same time: the problem that says so. A refusal by any other key is not
     * that case and goes on as it is, an error of the server (ADR 206).
     */
    private static RuntimeException documentTakenOr(DuplicateKeyException refused) {
        return DatabaseRefusals.by(refused, DOCUMENT_KEY) ? AccountsProblems.holderDocumentTaken() : refused;
    }
}
