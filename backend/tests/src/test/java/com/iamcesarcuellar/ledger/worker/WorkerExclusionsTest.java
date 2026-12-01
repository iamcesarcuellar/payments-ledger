package com.iamcesarcuellar.ledger.worker;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * The worker leaves out web security and JPA by naming their auto-configurations (it never serves the panel and never
 * uses identity's JPA). A name that an upgrade of Spring Boot renamed would no longer leave anything out: each name must
 * still be a class on the worker's classpath.
 */
@Tag("unit")
class WorkerExclusionsTest {

    @Test
    void everyAutoConfigurationTheWorkerLeavesOutStillExists() {
        String[] excluded = LedgerWorkerApplication.class
                .getAnnotation(SpringBootApplication.class)
                .excludeName();
        assertThat(excluded).isNotEmpty();
        List<String> missing = new ArrayList<>();
        for (String name : excluded) {
            try {
                Class.forName(name, false, LedgerWorkerApplication.class.getClassLoader());
            } catch (ClassNotFoundException gone) {
                missing.add(name);
            }
        }
        assertThat(missing)
                .as("auto-configurations the worker names but that no longer exist")
                .isEmpty();
    }
}
