package com.iamcesarcuellar.ledger.simulator.bank;

import com.iamcesarcuellar.ledger.common.problem.ApiProblem;
import org.springframework.http.HttpStatus;

/** The problems of the simulated bank. Each slug is documented in docs/api/problems.md, under the simulated bank. */
public final class BankProblems {

    public static final String ACCOUNT_NOT_FOUND = "bank-account-not-found";
    public static final String FILE_NOT_FOUND = "bank-file-not-found";
    public static final String BATCH_NOT_FOUND = "bank-batch-not-found";
    public static final String FILE_INVALID = "bank-file-invalid";
    public static final String FILE_CONFLICT = "bank-file-conflict";
    public static final String DEPOSIT_REFERENCE_REUSED = "bank-deposit-reference-reused";
    public static final String FAULT_NOT_FOUND = "bank-fault-not-found";

    private BankProblems() {}

    public static ApiProblem accountNotFound() {
        return new ApiProblem(
                HttpStatus.NOT_FOUND,
                ACCOUNT_NOT_FOUND,
                "Account not found",
                "That participant is no client of the simulated bank: only the ledger's participants of the simulator are.");
    }

    public static ApiProblem fileNotFound() {
        return new ApiProblem(
                HttpStatus.NOT_FOUND,
                FILE_NOT_FOUND,
                "File not found",
                "No file of the simulated bank has that identifier.");
    }

    public static ApiProblem batchNotFound() {
        return new ApiProblem(
                HttpStatus.NOT_FOUND,
                BATCH_NOT_FOUND,
                "Batch not found",
                "The simulated bank received no batch with that message from this participant.");
    }

    public static ApiProblem fileInvalid() {
        return new ApiProblem(
                HttpStatus.BAD_REQUEST,
                FILE_INVALID,
                "File not valid",
                "The body is not a pain.001.001.09 the simulated bank reads: one or more transactions in COP, each with a "
                        + "creditor bank, account and name and its own end-to-end identifier, and a count and a control sum "
                        + "that match them.");
    }

    public static ApiProblem fileConflict(String messageId) {
        return new ApiProblem(
                        HttpStatus.CONFLICT,
                        FILE_CONFLICT,
                        "Message used with other content",
                        "The simulated bank received a file with that message identifier and other content; a file with the same "
                                + "message and the same content answers the same.")
                .with("messageId", messageId);
    }

    public static ApiProblem depositReferenceReused(String reference) {
        return new ApiProblem(
                        HttpStatus.CONFLICT,
                        DEPOSIT_REFERENCE_REUSED,
                        "Deposit reference used",
                        "The account has a deposit with that reference and another amount; a reference is used once per account.")
                .with("reference", reference);
    }

    public static ApiProblem faultNotFound() {
        return new ApiProblem(
                HttpStatus.NOT_FOUND,
                FAULT_NOT_FOUND,
                "Fault not found",
                "The simulated bank has no fault of that kind.");
    }
}
