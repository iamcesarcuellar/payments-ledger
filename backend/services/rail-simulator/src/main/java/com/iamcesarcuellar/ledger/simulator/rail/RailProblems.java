package com.iamcesarcuellar.ledger.simulator.rail;

import com.iamcesarcuellar.ledger.common.problem.ApiProblem;
import org.springframework.http.HttpStatus;

/** The problems of the simulator's API. Each slug is documented in docs/api/problems.md, under the simulated rail. */
public final class RailProblems {

    public static final String PARTICIPANT_NOT_FOUND = "rail-participant-not-found";
    public static final String KEY_NOT_RESOLVED = "rail-key-not-resolved";
    public static final String TRANSFER_NOT_FOUND = "rail-transfer-not-found";
    public static final String QR_CODE_INVALID = "rail-qr-code-invalid";
    public static final String END_TO_END_ID_REUSED = "rail-end-to-end-id-reused";
    public static final String FAULT_NOT_FOUND = "rail-fault-not-found";
    public static final String KEY_TAKEN = "rail-key-taken";
    public static final String SIGNATURE_INVALID = "rail-signature-invalid";
    public static final String MESSAGE_INVALID = "rail-message-invalid";

    private RailProblems() {}

    public static ApiProblem participantNotFound() {
        return new ApiProblem(
                HttpStatus.NOT_FOUND,
                PARTICIPANT_NOT_FOUND,
                "Participant not found",
                "No participant of the simulated rail has that identifier.");
    }

    public static ApiProblem keyNotResolved() {
        return new ApiProblem(
                HttpStatus.NOT_FOUND,
                KEY_NOT_RESOLVED,
                "Key not resolved",
                "No active key of the directory has that type and value.");
    }

    public static ApiProblem transferNotFound() {
        return new ApiProblem(
                HttpStatus.NOT_FOUND,
                TRANSFER_NOT_FOUND,
                "Transfer not found",
                "No transfer of the simulated rail has that identifier.");
    }

    /** {@code reason}: format, crc, not_simulated_rail, amount, amount_mismatch. */
    public static ApiProblem qrCodeInvalid(String reason) {
        return new ApiProblem(
                        HttpStatus.UNPROCESSABLE_CONTENT,
                        QR_CODE_INVALID,
                        "QR code not valid",
                        "The content is not a QR code of the simulated rail that can be paid (" + reason + ").")
                .with("pointer", "#/qr")
                .with("reason", reason);
    }

    public static ApiProblem endToEndIdReused() {
        return new ApiProblem(
                        HttpStatus.CONFLICT,
                        END_TO_END_ID_REUSED,
                        "End-to-end identifier reused",
                        "The external participant already sent an order with that end-to-end identifier and other content "
                                + "(AM05, Duplication).")
                .with("reason", "AM05");
    }

    public static ApiProblem faultNotFound() {
        return new ApiProblem(
                HttpStatus.NOT_FOUND,
                FAULT_NOT_FOUND,
                "Fault not found",
                "The simulated rail has no fault of that kind.");
    }

    public static ApiProblem keyTaken() {
        return new ApiProblem(
                        HttpStatus.CONFLICT,
                        KEY_TAKEN,
                        "Key taken",
                        "That key belongs to another account in the directory.")
                .with("reason", "taken");
    }

    /** A 401 of the simulator's endpoints, whose challenge names the scheme they take: a participant's signature. */
    public static ApiProblem signatureInvalid() {
        return new ApiProblem(
                        HttpStatus.UNAUTHORIZED,
                        SIGNATURE_INVALID,
                        "Signature not valid",
                        "The message carries no valid, recent signature of a participant of the rail.")
                .header("WWW-Authenticate", "Rail-Signature realm=\"rail\"");
    }

    public static ApiProblem messageInvalid(String detail) {
        return new ApiProblem(HttpStatus.BAD_REQUEST, MESSAGE_INVALID, "Message not valid", detail);
    }
}
