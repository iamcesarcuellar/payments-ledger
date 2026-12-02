package com.iamcesarcuellar.ledger.tests.guarantees;

import static org.assertj.core.api.Assertions.assertThat;

import com.iamcesarcuellar.ledger.testing.RunCounters;
import java.sql.SQLException;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.TestFactory;

/**
 * Each guarantee of the database, tried by SQL on the test database (ADR 128): every violation must be refused by the very
 * guarantee it names, and every edge must be accepted. What this shows is that the database refuses each violation that
 * was tried; a violation nobody wrote is not covered by it, which is why the inventory test asks for one per guarantee.
 */
@Tag("guarantees")
@Order(1) // Before the tests that run the worker's jobs over the whole database (RunOrder).
class GuaranteeTest {

    private static CaseRunner runner;

    @BeforeAll
    static void start() throws SQLException {
        runner = new CaseRunner(Fixture.load());
    }

    @AfterAll
    static void stop() throws SQLException {
        runner.close();
    }

    @TestFactory
    Stream<DynamicTest> eachGuaranteeRefusesWhatViolatesItAndAcceptsItsEdges() {
        return AllCases.all().stream()
                .map(tried -> DynamicTest.dynamicTest(tried.toString(), () -> {
                    String problem = runner.run(tried);
                    if (tried.violation) {
                        RunCounters.guaranteeCase();
                    }
                    assertThat(problem).as(tried.toString()).isNull();
                }));
    }
}
