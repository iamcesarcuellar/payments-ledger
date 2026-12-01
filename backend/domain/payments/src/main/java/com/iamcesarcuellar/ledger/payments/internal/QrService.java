package com.iamcesarcuellar.ledger.payments.internal;

import com.iamcesarcuellar.ledger.accounts.AccountsProblems;
import com.iamcesarcuellar.ledger.accounts.WalletDirectory;
import com.iamcesarcuellar.ledger.accounts.WalletSummary;
import com.iamcesarcuellar.ledger.common.problem.CommonProblems;
import com.iamcesarcuellar.ledger.identity.ActiveOrganization;
import com.iamcesarcuellar.ledger.identity.Permission;
import com.iamcesarcuellar.ledger.payments.KeyStatus;
import com.iamcesarcuellar.ledger.payments.PaymentsProblems;
import java.security.SecureRandom;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;

/**
 * The QR codes of a wallet's active key (ADR 41): static (the key alone, the payer types the amount) or dynamic
 * (the key, an amount and a reference, which reaches the ledger with the payment). The ledger hands out the
 * content; the panel draws the image.
 */
@Service
public class QrService {

    private static final Pattern REFERENCE = Pattern.compile("[A-Za-z0-9-]{1,25}");
    private static final Pattern CATEGORY = Pattern.compile("[0-9]{4}");
    private static final String REFERENCE_CHARACTERS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final SecureRandom RANDOM = new SecureRandom();

    /** A QR code's content and what it says. */
    public record QrCode(
            String content,
            boolean dynamic,
            WalletKey key,
            Long amount,
            String reference,
            String merchantName,
            String merchantCity,
            String merchantCategory) {}

    private final KeyRepository keys;
    private final WalletDirectory wallets;
    private final PaymentsProperties properties;

    public QrService(KeyRepository keys, WalletDirectory wallets, PaymentsProperties properties) {
        this.keys = keys;
        this.wallets = wallets;
        this.properties = properties;
    }

    /**
     * The code for the key; dynamic when an amount is given, with the reference given or one generated, and
     * static otherwise. The merchant category is "0000" when none is given.
     */
    public QrCode generate(
            ActiveOrganization active,
            UUID walletId,
            UUID keyId,
            Long amount,
            String reference,
            String merchantCategory) {
        active.require(Permission.KEYS_MANAGE);
        UUID organizationId = active.organizationId();
        WalletSummary wallet = wallets.find(organizationId, walletId).orElseThrow(AccountsProblems::walletNotFound);
        WalletKey key = keys.find(organizationId, keyId)
                .filter(candidate -> candidate.walletId().equals(walletId))
                .orElseThrow(PaymentsProblems::keyNotFound);
        if (key.status() != KeyStatus.ACTIVE) {
            throw PaymentsProblems.keyNotActive(key.id(), key.status());
        }
        if (amount != null && (amount < 1 || amount > properties.maxAmount())) {
            throw PaymentsProblems.paymentAmountOutOfRange(properties.maxAmount());
        }
        if (amount == null && reference != null) {
            throw CommonProblems.invalidParameter(
                    "reference", "Only a dynamic code, one with an amount, carries a reference.");
        }
        if (reference != null && !REFERENCE.matcher(reference).matches()) {
            throw CommonProblems.invalidParameter("reference", "A reference is 1 to 25 letters, digits or hyphens.");
        }
        if (merchantCategory != null && !CATEGORY.matcher(merchantCategory).matches()) {
            throw CommonProblems.invalidParameter("merchantCategory", "A merchant category is four digits.");
        }
        String category = merchantCategory == null ? "0000" : merchantCategory;
        String label = amount == null ? null : reference == null ? generatedReference() : reference;
        String name = QrCodes.ascii(wallet.holderName(), 25);
        String city = QrCodes.ascii(properties.qrCity(), 15);
        String content = QrCodes.content(
                key.type(), key.value(), category, amount, label, wallet.holderName(), properties.qrCity());
        return new QrCode(content, amount != null, key, amount, label, name, city, category);
    }

    private static String generatedReference() {
        StringBuilder reference = new StringBuilder("QR-");
        for (int index = 0; index < 8; index++) {
            reference.append(REFERENCE_CHARACTERS.charAt(RANDOM.nextInt(REFERENCE_CHARACTERS.length())));
        }
        return reference.toString();
    }
}
