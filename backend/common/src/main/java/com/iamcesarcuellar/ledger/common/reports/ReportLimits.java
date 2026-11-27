package com.iamcesarcuellar.ledger.common.reports;

import com.iamcesarcuellar.ledger.common.problem.CommonProblems;
import java.time.Duration;
import java.time.Instant;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * The limits of every report (ADR 110), under {@code ledger.reports}: the longest period one report covers and the most
 * rows one answer carries, whether it is downloaded as CSV or read as JSON in one piece. What goes past them is refused
 * with a problem that names the limit, before anything is written. {@code settleMargin} is how long after its end a
 * period of the movements projection is taken as closed: an entry is numbered by the instant it holds its locks and
 * commits a moment later.
 */
@ConfigurationProperties("ledger.reports")
public record ReportLimits(@DefaultValue("P366D") Duration maxPeriod, @DefaultValue("100000") int maxRows,
        @DefaultValue("PT5S") Duration settleMargin) {

    /** Checks a period [from, to): {@code from} before {@code to}, and no longer than the longest period. */
    public void checkPeriod(Instant from, Instant to) {
        if (from == null) {
            throw CommonProblems.invalidParameter("from", "A report needs the start of its period: from, an ISO 8601 instant.");
        }
        if (!from.isBefore(to)) {
            throw CommonProblems.invalidParameter("to", "The end of the period comes after its start.");
        }
        if (Duration.between(from, to).compareTo(maxPeriod) > 0) {
            throw ReportProblems.periodTooLong(maxPeriod);
        }
    }

    /** Checks how many rows an answer would carry. */
    public void checkRows(String report, long rows) {
        if (rows > maxRows) {
            throw ReportProblems.tooManyRows(report, rows, maxRows);
        }
    }
}
