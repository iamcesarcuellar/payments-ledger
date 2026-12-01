package com.iamcesarcuellar.ledger.testing;

import com.iamcesarcuellar.ledger.payouts.bank.PayoutBank;
import com.iamcesarcuellar.ledger.reconciliation.rail.SettlementFiles;
import jakarta.servlet.Filter;
import java.time.Clock;
import javax.sql.DataSource;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.core.Ordered;

/**
 * What the tests' application puts in place of the outside world (ADR 130): the test clock, the doubles of the rail, the
 * bank and the mailbox of settlement files at the ledger's own ports, and the tests' point of failure around the data
 * source, armed per request by a header (ADR 127). None of it exists outside the tests.
 */
@Configuration(proxyBeanMethods = false)
class TestBeans {

    @Bean
    @Primary
    TestClock testClock() {
        return TestApplication.CLOCK;
    }

    @Bean
    @Primary
    TestRail testRail(Clock clock) {
        return new TestRail(clock);
    }

    @Bean
    @Primary
    TestBank testBank(@Qualifier("payoutBank") PayoutBank real, Clock clock) {
        return new TestBank(real, clock);
    }

    @Bean
    @Primary
    TestSettlementFiles testSettlementFiles(@Qualifier("settlementFiles") SettlementFiles real, Clock clock) {
        return new TestSettlementFiles(real, clock);
    }

    @Bean
    static BeanPostProcessor faultPointDataSource() {
        return new BeanPostProcessor() {
            @Override
            public Object postProcessAfterInitialization(Object bean, String name) {
                return bean instanceof DataSource dataSource && "dataSource".equals(name)
                        ? FaultPoint.wrap(dataSource)
                        : bean;
            }
        };
    }

    /** Arms the point of failure for the request that asks for it, on the request's own thread, and disarms it after. */
    @Bean
    FilterRegistrationBean<Filter> faultPointFilter() {
        Filter filter = (request, response, chain) -> {
            String step = ((jakarta.servlet.http.HttpServletRequest) request).getHeader(FaultPoint.HEADER);
            if (step != null) {
                FaultPoint.arm(Integer.parseInt(step));
            }
            try {
                chain.doFilter(request, response);
            } finally {
                FaultPoint.disarm();
            }
        };
        FilterRegistrationBean<Filter> registration = new FilterRegistrationBean<>(filter);
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE);
        return registration;
    }
}
