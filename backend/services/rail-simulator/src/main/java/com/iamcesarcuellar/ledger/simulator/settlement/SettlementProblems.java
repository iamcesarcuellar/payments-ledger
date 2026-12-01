package com.iamcesarcuellar.ledger.simulator.settlement;

import com.iamcesarcuellar.ledger.common.problem.ApiProblem;
import org.springframework.http.HttpStatus;

/** The problems of the rail's settlement day. Each slug is documented in docs/api/problems.md, under the simulated rail. */
public final class SettlementProblems {

    public static final String FILE_NOT_FOUND = "rail-file-not-found";
    public static final String FAULT_NOT_FOUND = "rail-mailbox-fault-not-found";

    private SettlementProblems() {}

    public static ApiProblem fileNotFound() {
        return new ApiProblem(
                HttpStatus.NOT_FOUND,
                FILE_NOT_FOUND,
                "Settlement file not found",
                "No settlement file of the simulated rail has that identifier for this participant.");
    }

    public static ApiProblem faultNotFound() {
        return new ApiProblem(
                HttpStatus.NOT_FOUND,
                FAULT_NOT_FOUND,
                "Fault not found",
                "The mailbox of the simulated rail has no fault of that kind.");
    }
}
