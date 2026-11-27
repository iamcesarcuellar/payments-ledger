package com.iamcesarcuellar.ledger.common.reports;

import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The limits and the measures every report shares, in the services that scan this package. */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(ReportLimits.class)
public class ReportsConfiguration {

    @Bean
    ReportMetrics reportMetrics(MeterRegistry meters) {
        return new ReportMetrics(meters);
    }
}
