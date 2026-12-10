package com.iamcesarcuellar.ledger.ledger;

import com.iamcesarcuellar.ledger.common.problem.ApiProblem;
import java.util.UUID;
import org.springframework.http.HttpStatus;

/**
 * The problems the ledger reports. Each slug is documented in docs/api/problems.md. Members named
 * {@code pointer} are JSON Pointers into the request, such as {@code #/lines/1/amount}.
 */
public final class LedgerProblems {

    public static final String ENTRY_NOT_FOUND = "entry-not-found";
    public static final String TOO_FEW_LINES = "too-few-lines";
    public static final String TOO_MANY_LINES = "too-many-lines";
    public static final String ENTRY_UNBALANCED = "entry-unbalanced";
    public static final String UNKNOWN_ACCOUNT = "unknown-account";
    public static final String NOT_A_POSTING_ACCOUNT = "not-a-posting-account";
    public static final String ACCOUNT_CLOSED = "account-closed";
    public static final String CURRENCY_MISMATCH = "currency-mismatch";
    public static final String AMOUNT_OUT_OF_RANGE = "amount-out-of-range";
    public static final String INSUFFICIENT_FUNDS = "insufficient-funds";
    public static final String ENTRY_ALREADY_REVERSED = "entry-already-reversed";
    public static final String REVERSAL_NOT_REVERSIBLE = "reversal-not-reversible";
    public static final String ENTRY_FROM_OPERATION = "entry-from-operation";
    public static final String SEAL_NOT_FOUND = "seal-not-found";
    public static final String STATEMENT_ACCOUNT_REQUIRED = "statement-account-required";

    private LedgerProblems() {}

    public static ApiProblem sealNotFound() {
        return new ApiProblem(
                HttpStatus.NOT_FOUND,
                SEAL_NOT_FOUND,
                "Seal not found",
                "No seal with that number exists in this organization.");
    }

    /** A statement names one posting account, or one wallet, and never both. */
    public static ApiProblem statementAccountRequired() {
        return new ApiProblem(
                HttpStatus.BAD_REQUEST,
                STATEMENT_ACCOUNT_REQUIRED,
                "Account required",
                "Name the account of the statement with accountId, or a wallet with walletId, and not both.");
    }

    public static ApiProblem entryNotFound() {
        return new ApiProblem(
                HttpStatus.NOT_FOUND,
                ENTRY_NOT_FOUND,
                "Entry not found",
                "No journal entry with that identifier exists in this organization.");
    }

    public static ApiProblem tooFewLines() {
        return new ApiProblem(
                        HttpStatus.UNPROCESSABLE_CONTENT,
                        TOO_FEW_LINES,
                        "Too few lines",
                        "An entry has at least " + Money.MIN_LINES + " lines.")
                .with("minimum", Money.MIN_LINES);
    }

    public static ApiProblem tooManyLines() {
        return new ApiProblem(
                        HttpStatus.UNPROCESSABLE_CONTENT,
                        TOO_MANY_LINES,
                        "Too many lines",
                        "An entry has at most " + Money.MAX_LINES + " lines.")
                .with("maximum", Money.MAX_LINES);
    }

    /** Debits and credits differ in a currency; {@code debits} and {@code credits} are its two totals. */
    public static ApiProblem entryUnbalanced(String currency, long debits, long credits) {
        return new ApiProblem(
                        HttpStatus.UNPROCESSABLE_CONTENT,
                        ENTRY_UNBALANCED,
                        "Entry does not balance",
                        "In " + currency + " the debits add up to " + debits + " and the credits to " + credits
                                + " (minor units): they differ by " + Math.abs(debits - credits) + ".")
                .with("currency", currency)
                .with("debits", debits)
                .with("credits", credits)
                .with("difference", debits - credits);
    }

    public static ApiProblem unknownAccount(String pointer, UUID accountId) {
        return new ApiProblem(
                        HttpStatus.UNPROCESSABLE_CONTENT,
                        UNKNOWN_ACCOUNT,
                        "Unknown account",
                        "No account " + accountId + " exists in this organization.")
                .with("pointer", pointer)
                .with("accountId", accountId);
    }

    public static ApiProblem notAPostingAccount(String pointer, UUID accountId, String code) {
        return new ApiProblem(
                        HttpStatus.UNPROCESSABLE_CONTENT,
                        NOT_A_POSTING_ACCOUNT,
                        "Not a posting account",
                        "Account " + code + " is a group: only posting accounts receive entries.")
                .with("pointer", pointer)
                .with("accountId", accountId);
    }

    public static ApiProblem accountClosed(String pointer, UUID accountId, String code) {
        return new ApiProblem(
                        HttpStatus.UNPROCESSABLE_CONTENT,
                        ACCOUNT_CLOSED,
                        "Account closed",
                        "Account " + code + " is closed: no entry reaches it until it is reopened.")
                .with("pointer", pointer)
                .with("accountId", accountId);
    }

    public static ApiProblem currencyMismatch(
            String pointer, UUID accountId, String lineCurrency, String accountCurrency) {
        return new ApiProblem(
                        HttpStatus.UNPROCESSABLE_CONTENT,
                        CURRENCY_MISMATCH,
                        "Currency mismatch",
                        "The amount is in " + lineCurrency + ", but its account holds " + accountCurrency + ".")
                .with("pointer", pointer)
                .with("accountId", accountId)
                .with("accountCurrency", accountCurrency);
    }

    /** An amount outside 1 to {@link Money#MAX_AMOUNT}, or an entry total above it. */
    public static ApiProblem amountOutOfRange(String pointer) {
        return new ApiProblem(
                        HttpStatus.UNPROCESSABLE_CONTENT,
                        AMOUNT_OUT_OF_RANGE,
                        "Amount out of range",
                        "Amounts are whole numbers of the currency's minor unit, from 1 to " + Money.MAX_AMOUNT
                                + ", and so is an entry's total in each currency.")
                .with("pointer", pointer)
                .with("minimum", 1)
                .with("maximum", Money.MAX_AMOUNT);
    }

    /** The account's running total of debits or credits would pass {@link Money#MAX_TURNOVER}. */
    public static ApiProblem turnoverOutOfRange(UUID accountId) {
        return new ApiProblem(
                        HttpStatus.UNPROCESSABLE_CONTENT,
                        AMOUNT_OUT_OF_RANGE,
                        "Amount out of range",
                        "The entry would take the account's total of debits or credits past " + Money.MAX_TURNOVER
                                + ".")
                .with("accountId", accountId)
                .with("maximum", Money.MAX_TURNOVER);
    }

    /**
     * The account may not go negative, and the entry would take its available balance (its balance minus
     * what its holds set aside) below zero: held money cannot be spent by an entry.
     */
    public static ApiProblem insufficientFunds(UUID accountId, String code, String currency) {
        return new ApiProblem(
                        HttpStatus.UNPROCESSABLE_CONTENT,
                        INSUFFICIENT_FUNDS,
                        "Insufficient funds",
                        "Account " + code
                                + " may not go negative, and the entry would take its available balance (its balance "
                                + "minus what is held) below zero in " + currency + ".")
                .with("accountId", accountId)
                .with("currency", currency);
    }

    public static ApiProblem entryAlreadyReversed(UUID reversalId) {
        return new ApiProblem(
                        HttpStatus.CONFLICT,
                        ENTRY_ALREADY_REVERSED,
                        "Entry already reversed",
                        "The entry was already reversed by " + reversalId + ".")
                .with("reversalId", reversalId);
    }

    /**
     * The entry was recorded by an operation (a payment, a return, the capture of a hold that comes from an
     * operation): only its own module undoes it, so that the ledger and the rail never disagree (ADR 57).
     */
    public static ApiProblem entryFromOperation(UUID entryId, Origin origin) {
        return new ApiProblem(
                        HttpStatus.CONFLICT,
                        ENTRY_FROM_OPERATION,
                        "Entry undone by its operation",
                        "The entry was recorded by an operation (" + origin.type()
                                + "); only that operation undoes it, so it " + "is not reversed by hand.")
                .with("entryId", entryId)
                .with("originType", origin.type())
                .with("originId", origin.id());
    }

    public static ApiProblem reversalNotReversible() {
        return new ApiProblem(
                HttpStatus.CONFLICT,
                REVERSAL_NOT_REVERSIBLE,
                "Reversals are not reversed",
                "This entry is a reversal; reversing it again would hide the mistake. Record a new entry instead.");
    }
}
