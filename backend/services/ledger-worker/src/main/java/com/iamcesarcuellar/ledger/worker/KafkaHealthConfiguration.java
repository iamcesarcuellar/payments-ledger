package com.iamcesarcuellar.ledger.worker;

import com.iamcesarcuellar.ledger.worker.events.ConsumerSettings;
import java.util.HashMap;
import java.util.Map;
import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.AdminClientConfig;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.core.KafkaAdmin;

@Configuration(proxyBeanMethods = false)
class KafkaHealthConfiguration {

    /**
     * A long-lived admin client with short timeouts, reused by every health check; it reaches the brokers as the
     * consumers do (ADR 238).
     */
    @Bean(destroyMethod = "close")
    Admin kafkaHealthAdmin(KafkaAdmin kafkaAdmin, ObjectProvider<ConsumerSettings> consumers) {
        Map<String, Object> config = new HashMap<>(kafkaAdmin.getConfigurationProperties());
        consumers.ifAvailable(settings -> config.putAll(settings.security().clientSettings()));
        config.put(AdminClientConfig.CLIENT_ID_CONFIG, "ledger-worker-health");
        config.put(AdminClientConfig.REQUEST_TIMEOUT_MS_CONFIG, 3_000);
        config.put(AdminClientConfig.DEFAULT_API_TIMEOUT_MS_CONFIG, 3_000);
        return Admin.create(config);
    }

    /** Registered as the "kafka" health contributor, part of the readiness group. */
    @Bean
    HealthIndicator kafkaHealthIndicator(Admin kafkaHealthAdmin) {
        return new KafkaHealthIndicator(kafkaHealthAdmin);
    }
}
