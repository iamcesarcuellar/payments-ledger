package com.iamcesarcuellar.ledger.common.telemetry;

import com.zaxxer.hikari.HikariDataSource;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The database's errors leave each service without the values of the row they refused (ADR 179). PostgreSQL tells those
 * values in the detail of its error (the key that already exists, the row a check refused), and the driver copies that
 * detail into its exception's message, which a log line or a trace may carry. Every pool of the service is told not to,
 * before it opens its first connection: the message keeps the constraint's name, and the detail stays in the error's own
 * fields, which no code of the product logs or answers.
 */
@Configuration(proxyBeanMethods = false)
public class DatabaseErrorDetail {

    /** The driver's setting that keeps the server's detail out of its exceptions' messages. */
    public static final String SETTING = "logServerErrorDetail";

    @Bean
    static BeanPostProcessor databaseErrorsWithoutDetail() {
        return new BeanPostProcessor() {
            @Override
            public Object postProcessBeforeInitialization(Object bean, String beanName) {
                if (bean instanceof HikariDataSource pool) {
                    pool.addDataSourceProperty(SETTING, "false");
                }
                return bean;
            }
        };
    }
}
