package com.iamcesarcuellar.ledger.common.reports;

import com.iamcesarcuellar.ledger.common.problem.ApiProblem;
import java.time.Duration;
import org.springframework.http.HttpStatus;

/** The problems every report shares. Each slug is documented in docs/api/problems.md. */
public final class ReportProblems {

    public static final String PERIOD_TOO_LONG = "report-period-too-long";
    public static final String TOO_MANY_ROWS = "report-too-many-rows";

    private ReportProblems() {}

    public static ApiProblem periodTooLong(Duration maxPeriod) {
        return new ApiProblem(
                        HttpStatus.UNPROCESSABLE_CONTENT,
                        PERIOD_TOO_LONG,
                        "Period too long",
                        "A report covers at most " + maxPeriod.toDays() + " days; ask for a shorter period.")
                .with("maxDays", maxPeriod.toDays());
    }

    public static ApiProblem tooManyRows(String report, long rows, int maxRows) {
        return new ApiProblem(
                        HttpStatus.UNPROCESSABLE_CONTENT,
                        TOO_MANY_ROWS,
                        "Too many rows",
                        "This " + report + " would carry " + rows + " rows and one answer carries at most " + maxRows
                                + "; ask for a shorter period.")
                .with("rows", rows)
                .with("maxRows", maxRows);
    }
}
