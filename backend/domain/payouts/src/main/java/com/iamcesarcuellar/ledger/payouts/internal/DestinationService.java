package com.iamcesarcuellar.ledger.payouts.internal;

import com.iamcesarcuellar.ledger.accounts.AccountsProblems;
import com.iamcesarcuellar.ledger.accounts.WalletDirectory;
import com.iamcesarcuellar.ledger.accounts.WalletSummary;
import com.iamcesarcuellar.ledger.common.ids.Ids;
import com.iamcesarcuellar.ledger.identity.ActiveOrganization;
import com.iamcesarcuellar.ledger.identity.Permission;
import com.iamcesarcuellar.ledger.payments.RailParticipants;
import com.iamcesarcuellar.ledger.payouts.BankAccountType;
import com.iamcesarcuellar.ledger.payouts.DestinationStatus;
import com.iamcesarcuellar.ledger.payouts.PayoutsProblems;
import com.iamcesarcuellar.ledger.payouts.bank.PayoutBank;
import com.iamcesarcuellar.ledger.payouts.bank.PayoutBank.DestinationBank;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The bank accounts a wallet is paid out to (ADR 68). A destination copies, when it is added, the wallet holder's name
 * and identity document: without a document there is no destination. Its bank comes from the bank's directory, through
 * the bank's adapter; the bank's name is kept as the directory gave it, and a code the directory does not list is kept
 * without a name, since the bank is the one that decides when it pays (RC01). Destinations are added, listed and
 * deactivated, never edited or deleted.
 */
@Service
public class DestinationService {

    /** A bank account to add to a wallet. */
    public record NewDestination(String bankCode, BankAccountType accountType, String accountNumber) {}

    private final DestinationRepository destinations;
    private final WalletDirectory wallets;
    private final RailParticipants participants;
    private final PayoutBank bank;
    private final Clock clock;

    public DestinationService(
            DestinationRepository destinations,
            WalletDirectory wallets,
            RailParticipants participants,
            PayoutBank bank,
            Clock clock) {
        this.destinations = destinations;
        this.wallets = wallets;
        this.participants = participants;
        this.bank = bank;
        this.clock = clock;
    }

    /**
     * The banks the bank pays to, from its directory. The organization is enrolled in the simulator the first time it
     * needs the bank; no transaction is open while the bank is asked.
     */
    public List<DestinationBank> banks(ActiveOrganization active) {
        active.require(Permission.PAYOUTS_VIEW);
        List<DestinationBank> banks = bank.directory(participants.ensureEnrolled(active.organizationId()));
        if (banks.isEmpty()) {
            throw PayoutsProblems.bankUnavailable();
        }
        return banks;
    }

    @Transactional(readOnly = true)
    public List<Destination> list(ActiveOrganization active, UUID walletId) {
        active.require(Permission.PAYOUTS_VIEW);
        var _ = wallets.find(active.organizationId(), walletId).orElseThrow(AccountsProblems::walletNotFound);
        return destinations.ofWallet(active.organizationId(), walletId);
    }

    /**
     * Step 1 of adding a destination, with no transaction open: the wallet must take payouts, and the bank's directory
     * names the bank (a null name when it does not list the code). A directory the bank does not give, or gives in a way
     * the ledger cannot use, is 503 bank-unavailable.
     */
    public Optional<String> bankName(ActiveOrganization active, UUID walletId, String bankCode) {
        active.require(Permission.PAYOUTS_REQUEST);
        UUID organizationId = active.organizationId();
        checkWallet(wallets.find(organizationId, walletId).orElseThrow(AccountsProblems::walletNotFound));
        List<DestinationBank> directory = bank.directory(participants.ensureEnrolled(organizationId));
        if (directory.isEmpty()) {
            throw PayoutsProblems.bankUnavailable();
        }
        return directory.stream()
                .filter(candidate -> candidate.code().equals(bankCode))
                .map(DestinationBank::name)
                .findFirst();
    }

    /**
     * Step 2: writes the destination, with the holder's name and document as the wallet has them now. The same bank
     * account, active on the wallet already, is 409 payout-destination-already-exists.
     */
    @Transactional
    public Destination add(ActiveOrganization active, UUID walletId, NewDestination request, String bankName) {
        active.require(Permission.PAYOUTS_REQUEST);
        UUID organizationId = active.organizationId();
        WalletSummary wallet = wallets.find(organizationId, walletId).orElseThrow(AccountsProblems::walletNotFound);
        checkWallet(wallet);
        destinations
                .activeFor(walletId, request.bankCode(), request.accountNumber())
                .ifPresent(existing -> {
                    throw PayoutsProblems.destinationAlreadyExists(existing.id());
                });
        Instant now = clock.instant().truncatedTo(ChronoUnit.MILLIS);
        Destination destination = new Destination(
                Ids.newId(now),
                organizationId,
                walletId,
                request.bankCode(),
                bankName,
                request.accountType(),
                request.accountNumber(),
                wallet.holderName(),
                wallet.document().type(),
                wallet.document().number(),
                DestinationStatus.ACTIVE,
                now,
                active.actorId(),
                null,
                null);
        if (!destinations.insert(destination)) {
            UUID existing = destinations
                    .activeFor(walletId, request.bankCode(), request.accountNumber())
                    .map(Destination::id)
                    .orElse(null);
            throw PayoutsProblems.destinationAlreadyExists(existing);
        }
        return destination;
    }

    /** Deactivates a destination; deactivating it again answers it as it is. */
    @Transactional
    public Destination deactivate(ActiveOrganization active, UUID walletId, UUID destinationId) {
        active.require(Permission.PAYOUTS_REQUEST);
        UUID organizationId = active.organizationId();
        Destination destination = destinations
                .lock(organizationId, walletId, destinationId)
                .orElseThrow(PayoutsProblems::destinationNotFound);
        if (destination.isActive()) {
            Instant now = clock.instant().truncatedTo(ChronoUnit.MILLIS);
            destinations.deactivate(
                    destinationId,
                    active.actorId(),
                    now.isBefore(destination.createdAt()) ? destination.createdAt() : now);
        }
        return destinations.find(organizationId, walletId, destinationId).orElseThrow();
    }

    private static void checkWallet(WalletSummary wallet) {
        if (!"COP".equals(wallet.currency())) {
            throw PayoutsProblems.walletTakesNoPayouts(wallet.id(), PayoutsProblems.NoPayouts.CURRENCY);
        }
        if (!wallet.isActive()) {
            throw PayoutsProblems.walletTakesNoPayouts(wallet.id(), PayoutsProblems.NoPayouts.CLOSED);
        }
        if (wallet.document() == null) {
            throw PayoutsProblems.destinationDocumentRequired(wallet.id());
        }
    }
}
