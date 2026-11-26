package com.iamcesarcuellar.ledger.accounts.internal;

import com.iamcesarcuellar.ledger.identity.OrganizationCreated;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Gives every new organization its starter chart. A plain listener runs inside the transaction that
 * creates the organization, so the organization never exists without its chart.
 */
@Component
public class StarterChartListener {

    private static final Logger log = LoggerFactory.getLogger(StarterChartListener.class);

    private final ChartInstaller installer;

    public StarterChartListener(ChartInstaller installer) {
        this.installer = installer;
    }

    @EventListener
    public void on(OrganizationCreated event) {
        installer.installStarterChart(event.organizationId(), event.createdAt());
        log.info("Starter chart installed for organization {}", event.organizationId());
    }
}
