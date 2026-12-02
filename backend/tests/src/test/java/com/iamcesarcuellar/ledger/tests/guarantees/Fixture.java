package com.iamcesarcuellar.ledger.tests.guarantees;

import com.iamcesarcuellar.ledger.simulator.SimulatorSecrets;
import com.iamcesarcuellar.ledger.testing.Scenario;
import com.iamcesarcuellar.ledger.testing.TestApplication;
import com.iamcesarcuellar.ledger.testing.TestDatabase;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;

/**
 * The base rows of the guarantees (ADR 128): the scenario, made through the product, and the few rows it cannot leave in
 * the tests, written by SQL in the test database (guarantees/fixture.sql). Loaded once per run.
 */
final class Fixture {

    private static Scenario loaded;

    private Fixture() {}

    static synchronized Scenario load() {
        if (loaded != null) {
            return loaded;
        }
        Scenario scenario = Scenario.full();
        String sql;
        try (InputStream script = Fixture.class.getResourceAsStream("/guarantees/fixture.sql")) {
            // What the simulator keeps sealed (ADR 173, 174), sealed as it seals it, with the tests' example key.
            sql = new String(script.readAllBytes(), StandardCharsets.UTF_8)
                    .replace("${org}", "'" + scenario.org.id + "'")
                    .replace(
                            "${participantKey}",
                            "'"
                                    + TestApplication.RAIL_BOX.seal(
                                            "c3ludGhldGljLWtleS1vZi10aGUtdGVzdHMtMzJieXQ",
                                            SimulatorSecrets.participantKey("fixture-organization"))
                                    + "'")
                    .replace(
                            "${receiverSecret}",
                            "'"
                                    + TestApplication.RAIL_BOX.seal(
                                            "whsec_fixture_secret_of_the_tests_only",
                                            SimulatorSecrets.receiverSecret("fixture-receiver"))
                                    + "'");
        } catch (IOException unreadable) {
            throw new IllegalStateException(unreadable);
        }
        try (Connection connection = TestDatabase.connect();
                Statement statement = connection.createStatement()) {
            statement.execute(sql);
        } catch (SQLException refused) {
            throw new IllegalStateException("The guarantees' fixture was refused: " + refused.getMessage(), refused);
        }
        loaded = scenario;
        return scenario;
    }
}
