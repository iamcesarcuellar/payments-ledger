package com.iamcesarcuellar.ledger.identity.internal;

import com.iamcesarcuellar.ledger.identity.IdentityProblems;
import com.iamcesarcuellar.ledger.identity.IdentityProperties;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * What a new password must be (ADR 157): at least so many characters and at most so many, and not one that people use
 * most, nor one of those repeated, nor the person's own e-mail address or name. No rule of composition: a long phrase
 * of plain words is a good password. The list of common passwords is a file of the repository.
 */
@Component
public class PasswordPolicy {

    private static final String LIST = "/identity/common-passwords.txt";

    private final int minLength;
    private final int maxLength;
    private final Set<String> common;

    public PasswordPolicy(IdentityProperties properties) {
        this.minLength = properties.passwords().minLength();
        this.maxLength = properties.passwords().maxLength();
        if (minLength < 8 || maxLength < minLength) {
            throw new IllegalStateException("Passwords need at least 8 characters, and a longest length no shorter");
        }
        this.common = load();
    }

    /** The fewest characters a password may have. */
    public int minLength() {
        return minLength;
    }

    /** The most characters a password may have. */
    public int maxLength() {
        return maxLength;
    }

    /** Refuses a new password that breaks the policy, with the documented problem of each rule. */
    public void check(String password, String email, String displayName) {
        int length = password.codePointCount(0, password.length());
        if (length > maxLength) {
            throw IdentityProblems.passwordTooLong(maxLength);
        }
        if (length < minLength) {
            throw IdentityProblems.passwordTooShort(minLength);
        }
        if (isCommon(password, email, displayName)) {
            throw IdentityProblems.passwordTooCommon();
        }
    }

    boolean isCommon(String password, String email, String displayName) {
        String folded = fold(password);
        if (common.contains(folded) || repeats(folded)) {
            return true;
        }
        for (String own : new String[] {email, localPart(email), displayName, "payments-ledger", "paymentsledger"}) {
            if (own != null && !own.isBlank() && fold(own).equals(folded)) {
                return true;
            }
        }
        return false;
    }

    /** A common password, or one short piece, written again and again, such as passwordpassword or abcabcabcabc. */
    private boolean repeats(String folded) {
        for (int size = 1; size <= folded.length() / 2; size++) {
            if (folded.length() % size != 0) {
                continue;
            }
            String piece = folded.substring(0, size);
            if (piece.repeat(folded.length() / size).equals(folded) && (size <= 4 || common.contains(piece))) {
                return true;
            }
        }
        return false;
    }

    private static String localPart(String email) {
        if (email == null) {
            return null;
        }
        int at = email.indexOf('@');
        return at > 0 ? email.substring(0, at) : email;
    }

    private static String fold(String text) {
        return text.strip().toLowerCase(Locale.ROOT);
    }

    private static Set<String> load() {
        Set<String> passwords = new HashSet<>();
        try (InputStream stream = PasswordPolicy.class.getResourceAsStream(LIST)) {
            if (stream == null) {
                throw new IllegalStateException("The list of common passwords is missing: " + LIST);
            }
            BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8));
            for (String line = reader.readLine(); line != null; line = reader.readLine()) {
                if (!line.isBlank() && !line.startsWith("#")) {
                    passwords.add(line.strip());
                }
            }
        } catch (IOException unreadable) {
            throw new UncheckedIOException(unreadable);
        }
        return Set.copyOf(passwords);
    }
}
