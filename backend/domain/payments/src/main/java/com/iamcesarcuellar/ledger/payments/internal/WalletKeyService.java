package com.iamcesarcuellar.ledger.payments.internal;

import com.iamcesarcuellar.ledger.accounts.AccountsProblems;
import com.iamcesarcuellar.ledger.accounts.HolderKind;
import com.iamcesarcuellar.ledger.accounts.WalletDirectory;
import com.iamcesarcuellar.ledger.accounts.WalletSummary;
import com.iamcesarcuellar.ledger.common.ids.Ids;
import com.iamcesarcuellar.ledger.common.problem.CommonProblems;
import com.iamcesarcuellar.ledger.common.problem.InvalidField;
import com.iamcesarcuellar.ledger.identity.ActiveOrganization;
import com.iamcesarcuellar.ledger.identity.Permission;
import com.iamcesarcuellar.ledger.payments.KeyStatus;
import com.iamcesarcuellar.ledger.payments.KeyType;
import com.iamcesarcuellar.ledger.payments.PaymentsProblems;
import com.iamcesarcuellar.ledger.payments.PaymentsProblems.NoKeys;
import com.iamcesarcuellar.ledger.payments.PaymentsProblems.TypeNotAllowed;
import com.iamcesarcuellar.ledger.payments.rail.InstantPaymentRail;
import com.iamcesarcuellar.ledger.payments.rail.InstantPaymentRail.KeyRegistration;
import java.security.SecureRandom;
import java.text.Normalizer;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Payment keys of wallets (ADR 40). A key lives in the ledger and in the rail's directory, or in neither, and the
 * rail is never called with a transaction open:
 *
 * <ol>
 *   <li>registering writes the key pending (its type and value then belong to this wallet in the organization),
 *       commits, asks the rail to register it, and then makes it active, or refused when the rail says it belongs
 *       to another account. When the rail does not answer, the ledger asks the rail to forget it and refuses it;
 *       if that gets no answer either, the worker finishes the job later;</li>
 *   <li>cancelling marks the key cancelling (no payment reaches it any more), commits, asks the rail to forget it
 *       and then cancels it; without an answer it stays cancelling and the worker finishes the job.</li>
 * </ol>
 */
@Service
public class WalletKeyService {

    private static final Pattern MOBILE = Pattern.compile("3[0-9]{9}");
    private static final Pattern EMAIL = Pattern.compile("[^@\\s]+@[^@\\s]+\\.[^@\\s]+");
    private static final int EMAIL_LENGTH = 64;
    private static final String LETTERS_AND_DIGITS = "abcdefghijklmnopqrstuvwxyz0123456789";
    private static final SecureRandom RANDOM = new SecureRandom();
    /** A retry finds its own pending key only this long, well before the worker settles it (ADR 40). */
    private static final Duration RETRY_WINDOW = Duration.ofSeconds(60);

    /** A key about to be registered: pending in the ledger, with what the rail needs to register it. */
    public record PendingKey(
            WalletKey key, String participantId, String accountReference, String holderName, boolean merchant) {}

    private final KeyRepository keys;
    private final WalletDirectory wallets;
    private final ParticipantService participants;
    private final InstantPaymentRail rail;
    private final PaymentsMetrics metrics;
    private final TransactionTemplate transactions;
    private final Clock clock;

    public WalletKeyService(
            KeyRepository keys,
            WalletDirectory wallets,
            ParticipantService participants,
            InstantPaymentRail rail,
            PaymentsMetrics metrics,
            PlatformTransactionManager transactionManager,
            Clock clock) {
        this.keys = keys;
        this.wallets = wallets;
        this.participants = participants;
        this.rail = rail;
        this.metrics = metrics;
        this.transactions = new TransactionTemplate(transactionManager);
        this.clock = clock;
    }

    public List<WalletKey> list(ActiveOrganization active, UUID walletId) {
        active.require(Permission.KEYS_VIEW);
        wallet(active.organizationId(), walletId);
        return keys.ofWallet(active.organizationId(), walletId);
    }

    /**
     * First step of a registration: checks the wallet and the key, enrolls the organization in the rail when it
     * is the first time, and writes the key pending, or finds the one a retry of the same request wrote.
     */
    public PendingKey prepare(
            ActiveOrganization active, UUID walletId, KeyType type, String typedValue, String requestKey) {
        active.require(Permission.KEYS_MANAGE);
        UUID organizationId = active.organizationId();
        WalletSummary wallet = wallet(organizationId, walletId);
        if (!"COP".equals(wallet.currency())) {
            throw PaymentsProblems.walletTakesNoKeys(walletId, NoKeys.CURRENCY);
        }
        if (!wallet.isActive()) {
            throw PaymentsProblems.walletTakesNoKeys(walletId, NoKeys.CLOSED);
        }
        if (type.isAssigned() && typedValue != null && !typedValue.isBlank()) {
            throw CommonProblems.invalidRequest(List.of(new InvalidField(
                    "#/value", "Null", "The ledger writes the value of a " + type.code() + " key itself.")));
        }
        // The key's type and value are checked before the rail is asked anything: a key the ledger refuses is refused
        // as
        // such, whether or not the rail answers the enrollment.
        String value = value(type, typedValue, wallet);
        String participantId = participants.ensureEnrolled(organizationId);
        boolean merchant = wallet.holderKind() == HolderKind.MERCHANT;
        PendingKey pending = transactions.execute(status -> {
            Optional<WalletKey> own = requestKey == null
                    ? Optional.empty()
                    : keys.findByRequest(organizationId, walletId, type, requestKey);
            if (own.isPresent()) {
                if (own.get().status() == KeyStatus.PENDING
                        && own.get().createdAt().isBefore(clock.instant().minus(RETRY_WINDOW))) {
                    throw PaymentsProblems.keyRegistrationInProgress(own.get().id());
                }
                return new PendingKey(own.get(), participantId, wallet.accountCode(), wallet.holderName(), merchant);
            }
            String candidate = value;
            for (int attempt = 0; attempt < 5; attempt++) {
                Instant now = clock.instant().truncatedTo(ChronoUnit.MILLIS);
                WalletKey key = new WalletKey(
                        Ids.newId(now),
                        organizationId,
                        walletId,
                        type,
                        candidate,
                        KeyStatus.PENDING,
                        requestKey,
                        now,
                        active.actorId(),
                        null,
                        null,
                        null,
                        null,
                        null,
                        null);
                if (keys.insertPending(key)) {
                    return new PendingKey(key, participantId, wallet.accountCode(), wallet.holderName(), merchant);
                }
                if (type != KeyType.ALPHANUMERIC && type != KeyType.MERCHANT_CODE) {
                    WalletKey taken =
                            keys.findLive(organizationId, type, candidate).orElse(null);
                    if (taken != null && taken.walletId().equals(walletId)) {
                        if (taken.status() == KeyStatus.PENDING) {
                            throw PaymentsProblems.keyRegistrationInProgress(taken.id());
                        }
                        // Two retries of one request that both found nothing of their own: the other one's key, which
                        // it registered a moment before, is the key this request asked for, answered as a replay would
                        // answer it (ADR 291).
                        if (taken.status() == KeyStatus.ACTIVE
                                && requestKey != null
                                && requestKey.equals(taken.requestKey())) {
                            return new PendingKey(
                                    taken, participantId, wallet.accountCode(), wallet.holderName(), merchant);
                        }
                    }
                    throw PaymentsProblems.keyAlreadyRegistered(
                            type, taken == null ? null : taken.walletId(), walletId);
                }
                candidate = value(type, null, wallet);
            }
            throw new IllegalStateException("No free " + type.code() + " value after five attempts");
        });
        return pending;
    }

    /** Second step: the rail registers the key in its directory; nothing of the ledger is held meanwhile. */
    public KeyRegistration.Result register(PendingKey pending) {
        if (pending.key().status() == KeyStatus.ACTIVE) {
            return KeyRegistration.Result.DONE;
        }
        WalletKey key = pending.key();
        return rail.registerKey(
                        pending.participantId(),
                        key.type(),
                        key.value(),
                        pending.accountReference(),
                        pending.holderName(),
                        pending.merchant())
                .result();
    }

    /** Last step when the rail registered the key: active, in the caller's transaction. */
    public WalletKey activate(UUID keyId) {
        WalletKey key = keys.lock(keyId).orElseThrow();
        if (key.status() == KeyStatus.PENDING) {
            keys.activate(keyId, clock.instant());
            metrics.keyChanged(key.type(), "registered");
        } else if (key.status() != KeyStatus.ACTIVE) {
            throw PaymentsProblems.keyRefusedMeanwhile(keyId, key.status());
        }
        return keys.lock(keyId).orElseThrow();
    }

    /**
     * Last step when the rail did not register the key: refused, so that it is in neither. Without an answer, the
     * rail is first asked to forget it; if that gets no answer either, the key stays pending for the worker.
     */
    public void refuse(PendingKey pending, KeyRegistration.Result result) {
        WalletKey key = pending.key();
        if (result == KeyRegistration.Result.NO_ANSWER
                && rail.cancelKey(pending.participantId(), key.type(), key.value())
                                .result()
                        != KeyRegistration.Result.DONE) {
            return;
        }
        String refusal = result == KeyRegistration.Result.TAKEN ? "taken" : "no_answer";
        transactions.executeWithoutResult(status -> {
            keys.lock(key.id());
            keys.refuse(key.id(), refusal, clock.instant());
        });
        metrics.keyChanged(key.type(), "refused");
    }

    /**
     * Cancels an active key: no payment reaches it from the moment it is cancelling, and it is cancelled once the
     * rail forgot it. Cancelling a cancelled key answers it as it is.
     */
    public WalletKey cancel(ActiveOrganization active, UUID walletId, UUID keyId) {
        active.require(Permission.KEYS_MANAGE);
        UUID organizationId = active.organizationId();
        WalletKey key = transactions.execute(status -> {
            WalletKey found = keys.find(organizationId, keyId)
                    .filter(candidate -> candidate.walletId().equals(walletId))
                    .orElseThrow(PaymentsProblems::keyNotFound);
            WalletKey locked = keys.lock(found.id()).orElseThrow();
            if (locked.status() == KeyStatus.ACTIVE) {
                keys.startCancelling(locked.id(), active.actorId(), clock.instant());
            } else if (locked.status() != KeyStatus.CANCELLING && locked.status() != KeyStatus.CANCELLED) {
                throw PaymentsProblems.keyNotActive(locked.id(), locked.status());
            }
            return keys.lock(locked.id()).orElseThrow();
        });
        if (key.status() == KeyStatus.CANCELLED) {
            return key;
        }
        String participantId = participants.participantOf(organizationId).orElseThrow();
        if (rail.cancelKey(participantId, key.type(), key.value()).result() != KeyRegistration.Result.DONE) {
            throw PaymentsProblems.railUnavailable();
        }
        return finishCancelling(key);
    }

    /** Cancelled, once the rail forgot the key. */
    public WalletKey finishCancelling(WalletKey key) {
        return transactions.execute(status -> {
            keys.lock(key.id());
            keys.cancelled(key.id(), clock.instant());
            metrics.keyChanged(key.type(), "cancelled");
            return keys.lock(key.id()).orElseThrow();
        });
    }

    /** Refused without an answer of the rail, once the rail forgot whatever it had of the key. */
    public void refuseUnanswered(WalletKey key) {
        transactions.executeWithoutResult(status -> {
            keys.lock(key.id());
            keys.refuse(key.id(), "no_answer", clock.instant());
        });
        metrics.keyChanged(key.type(), "refused");
    }

    private WalletSummary wallet(UUID organizationId, UUID walletId) {
        return wallets.find(organizationId, walletId).orElseThrow(AccountsProblems::walletNotFound);
    }

    /** The key's value as the ledger stores it: given (mobile, email), taken from the holder (document) or generated. */
    private static String value(KeyType type, String typed, WalletSummary wallet) {
        return switch (type) {
            case DOCUMENT -> {
                if (wallet.document() == null) {
                    throw PaymentsProblems.keyTypeNotAllowed(type, TypeNotAllowed.NO_DOCUMENT);
                }
                yield wallet.document().number();
            }
            case MOBILE -> {
                String digits = typed == null ? "" : typed.replaceAll("[\\s()-]", "");
                if (digits.startsWith("+57")) {
                    digits = digits.substring(3);
                }
                if (!MOBILE.matcher(digits).matches()) {
                    throw PaymentsProblems.keyValueInvalid(type);
                }
                yield digits;
            }
            case EMAIL -> {
                String email = typed == null ? "" : typed.strip().toLowerCase(Locale.ROOT);
                if (email.length() > EMAIL_LENGTH || !EMAIL.matcher(email).matches()) {
                    throw PaymentsProblems.keyValueInvalid(type);
                }
                yield email;
            }
            case ALPHANUMERIC -> alphanumeric(wallet.holderName());
            case MERCHANT_CODE -> {
                if (wallet.holderKind() != HolderKind.MERCHANT) {
                    throw PaymentsProblems.keyTypeNotAllowed(type, TypeNotAllowed.NOT_A_MERCHANT);
                }
                StringBuilder code = new StringBuilder();
                code.append(1 + RANDOM.nextInt(9));
                for (int digit = 1; digit < 10; digit++) {
                    code.append(RANDOM.nextInt(10));
                }
                yield code.toString();
            }
        };
    }

    /** @ and up to ten letters of the holder's name, then four random letters or digits: @tiendalaur7k2q. */
    private static String alphanumeric(String holderName) {
        String letters = Normalizer.normalize(holderName == null ? "" : holderName, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]", "");
        StringBuilder value = new StringBuilder("@").append(letters, 0, Math.min(10, letters.length()));
        for (int index = 0; index < 4; index++) {
            value.append(LETTERS_AND_DIGITS.charAt(RANDOM.nextInt(LETTERS_AND_DIGITS.length())));
        }
        return value.toString();
    }
}
