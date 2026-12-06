package com.iamcesarcuellar.ledger.accounts.internal;

import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Brings every chart up to the current {@link StarterChart#VERSION} before the API takes traffic, and again at a fixed
 * delay while it runs ({@code ledger.accounts.upgrade-charts-every}, a minute by default): charts of organizations
 * created before a system account existed receive it here. While two versions run at once during a change of version,
 * the version before goes on creating organizations with its own, older chart after the new one started; the new one
 * brings them up to date within that delay, with no restart (ADR 236). Charts are taken in batches with {@code FOR UPDATE
 * SKIP LOCKED}, so several instances can run it at once; a chart already up to date costs nothing but that read. Only
 * the API runs it ({@code ledger.accounts.upgrade-charts-at-start}), as it also applies the migrations.
 */
@Component
@ConditionalOnProperty(name = "ledger.accounts.upgrade-charts-at-start", havingValue = "true")
public class ChartUpgrader implements ApplicationRunner, DisposableBean {

    private static final Logger log = LoggerFactory.getLogger(ChartUpgrader.class);
    private static final int BATCH_SIZE = 100;

    private final ChartRepository charts;
    private final ChartInstaller installer;
    private final TransactionTemplate transactions;
    private final ObservationRegistry observations;
    private final Clock clock;
    private final Duration every;
    private final ScheduledExecutorService again = Executors.newSingleThreadScheduledExecutor(
            Thread.ofPlatform().name("chart-upgrader").daemon().factory());
    private volatile ScheduledFuture<?> rounds;

    public ChartUpgrader(
            ChartRepository charts,
            ChartInstaller installer,
            PlatformTransactionManager transactionManager,
            ObservationRegistry observations,
            Clock clock,
            @Value("${ledger.accounts.upgrade-charts-every:PT1M}") Duration every) {
        this.charts = charts;
        this.installer = installer;
        this.transactions = new TransactionTemplate(transactionManager);
        this.observations = observations;
        this.clock = clock;
        this.every = every;
    }

    @Override
    public void run(ApplicationArguments args) {
        upgrade();
        long millis = every.toMillis();
        rounds = again.scheduleWithFixedDelay(this::upgradeAgain, millis, millis, TimeUnit.MILLISECONDS);
    }

    /** Stops the rounds when the API stops; a round under way is interrupted, and its batch rolled back. */
    @Override
    public void destroy() {
        if (rounds != null) {
            rounds.cancel(true);
        }
        again.shutdownNow();
    }

    private void upgrade() {
        Observation.createNotStarted("ledger.accounts.chart.upgrade", observations)
                .contextualName("upgrade charts")
                .observe(this::upgradeAll);
    }

    /** A round while the API runs: a failure is logged and the next round tries again. */
    private void upgradeAgain() {
        try {
            upgrade();
        } catch (RuntimeException failed) {
            log.warn("The charts could not be brought up to date; the next round, in {}, tries again", every, failed);
        }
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
