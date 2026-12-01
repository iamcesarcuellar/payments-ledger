package com.iamcesarcuellar.ledger.accounts.internal;

import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Brings every chart up to the current {@link StarterChart#VERSION} before the API takes traffic:
 * charts of organizations created before a system account existed receive it here. Charts are taken
 * in batches with {@code FOR UPDATE SKIP LOCKED}, so several instances can start at once. Only the
 * API runs it ({@code ledger.accounts.upgrade-charts-at-start}), as it also applies the migrations.
 */
@Component
@ConditionalOnProperty(name = "ledger.accounts.upgrade-charts-at-start", havingValue = "true")
public class ChartUpgrader implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(ChartUpgrader.class);
    private static final int BATCH_SIZE = 100;

    private final ChartRepository charts;
    private final ChartInstaller installer;
    private final TransactionTemplate transactions;
    private final ObservationRegistry observations;
    private final Clock clock;

    public ChartUpgrader(
            ChartRepository charts,
            ChartInstaller installer,
            PlatformTransactionManager transactionManager,
            ObservationRegistry observations,
            Clock clock) {
        this.charts = charts;
        this.installer = installer;
        this.transactions = new TransactionTemplate(transactionManager);
        this.observations = observations;
        this.clock = clock;
    }

    @Override
    public void run(ApplicationArguments args) {
        Observation.createNotStarted("ledger.accounts.chart.upgrade", observations)
                .contextualName("upgrade charts")
                .observe(this::upgradeAll);
    }

    private void upgradeAll() {
        int upgradedCharts = 0;
        int addedAccounts = 0;
        int[] batch;
        do {
            batch = transactions.execute(status -> upgradeBatch());
            upgradedCharts += batch[0];
            addedAccounts += batch[1];
        } while (batch[0] == BATCH_SIZE);
        if (upgradedCharts > 0) {
            log.info(
                    "Upgraded {} charts to catalogue version {}, adding {} system accounts",
                    upgradedCharts,
                    StarterChart.VERSION,
                    addedAccounts);
        }
    }

    /** Returns the number of charts upgraded and of accounts added. */
    private int[] upgradeBatch() {
        List<UUID> outdated = charts.lockOutdated(StarterChart.VERSION, BATCH_SIZE);
        Instant now = clock.instant();
        int added = 0;
        for (UUID organizationId : outdated) {
            added += installer.addMissingSystemAccounts(organizationId, now);
            charts.markUpgraded(organizationId, StarterChart.VERSION, now);
        }
        return new int[] {outdated.size(), added};
    }
}
