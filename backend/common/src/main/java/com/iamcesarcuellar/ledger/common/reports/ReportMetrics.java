package com.iamcesarcuellar.ledger.common.reports;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.DistributionSummary;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.time.Duration;

/**
 * What reports measure: each report served, by report, format and outcome; its rows and its bytes; and how long it
 * took. A report refused by its limits counts with the problem that refused it.
 */
public class ReportMetrics {

    private final MeterRegistry meters;

    public ReportMetrics(MeterRegistry meters) {
        this.meters = meters;
    }

    /** {@code report} is statement, trial_balance or merchant_settlement; {@code format} json or csv. */
    public void served(String report, String format, long rows, long bytes, Duration took) {
        Counter.builder("ledger.reports.served")
                .description("Reports served, by report, format and outcome")
                .tag("report", report)
                .tag("format", format)
                .tag("outcome", "served")
                .register(meters)
                .increment();
        DistributionSummary.builder("ledger.reports.rows")
                .description("Rows of each report served")
                .tag("report", report)
                .tag("format", format)
                .register(meters)
                .record((double) rows);
        if (bytes >= 0) {
            DistributionSummary.builder("ledger.reports.size")
                    .description("Bytes of each report downloaded as CSV")
                    .baseUnit("bytes")
                    .tag("report", report)
                    .tag("format", format)
                    .register(meters)
                    .record((double) bytes);
        }
        Timer.builder("ledger.reports.duration")
                .description("How long each report took to read and write")
                .tag("report", report)
                .tag("format", format)
                .register(meters)
                .record(took);
    }

    public void refused(String report, String format, String reason) {
        Counter.builder("ledger.reports.served")
                .description("Reports served, by report, format and outcome")
                .tag("report", report)
                .tag("format", format)
                .tag("outcome", reason)
                .register(meters)
                .increment();
    }
}
