package com.iamcesarcuellar.ledger.tests.properties;

import static org.assertj.core.api.Assertions.assertThat;

import com.iamcesarcuellar.ledger.testing.Api;
import com.iamcesarcuellar.ledger.testing.Invariants;
import com.iamcesarcuellar.ledger.testing.Keys;
import com.iamcesarcuellar.ledger.testing.Property;
import com.iamcesarcuellar.ledger.testing.TestApplication;
import com.iamcesarcuellar.ledger.testing.TestDatabase;
import com.iamcesarcuellar.ledger.testing.TestOrg;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/**
 * The seals (ADR 106 to 109): for any ledger sealed in any number of lots, the verification passes; and for any change
 * of one field of an entry or of a line already sealed, every such field in turn, the verification fails and names that
 * entry, and passes again once the field is put back. The change is made in the test database with its triggers off for
 * that session (the only way to alter an entry, which is what sealing is for). Its check constraints still hold, and they
 * already refuse a change of a few fields on their own (the instant, tied to the identifier; the origin's type, tied to the
 * kind; the line's number, tied to the count and the key), so those are not among the changes tried.
 */
@Tag("properties")
class SealsPropertyTest {

    /** A field, which entry of the ledger it is changed on, and how to change it by one step. */
    private record Field(String table, String column, String target, String change) {}

    private static final List<Field> FIELDS = List.of(
            new Field("ledger.entries", "kind", "payout", "'payout_return'"),
            new Field("ledger.entries", "description", "any", "description || '.'"),
            new Field("ledger.entries", "line_count", "any", "line_count + 1"),
            new Field("ledger.entries", "recorded_by", "any", "'00000000-0000-7000-8000-0000000000ab'"),
            new Field("ledger.entries", "origin_id", "payout", "'00000000-0000-7000-8000-0000000000cd'"),
            new Field("ledger.entries", "reverses_entry_id", "reversal", "'00000000-0000-7000-8000-0000000000ef'"),
            new Field("ledger.entry_lines", "account_id", "any", "'00000000-0000-7000-8000-000000000012'"),
            new Field("ledger.entry_lines", "currency", "any", "'USD'"),
            new Field("ledger.entry_lines", "side", "any", "CASE side WHEN 'debit' THEN 'credit' ELSE 'debit' END"),
            new Field("ledger.entry_lines", "amount", "any", "amount + 1"));

    record Ledger(List<Integer> lots, int pick) {}

    @Test
    void aSealedLedgerVerifiesAndAnyChangedFieldOfASealedEntryIsNamed() {
        Property.of("sealed ledgers and changed fields", random -> {
                    List<Integer> lots = new ArrayList<>();
                    for (int lot = 1 + random.nextInt(4); lot > 0; lot--) {
                        lots.add(1 + random.nextInt(6));
                    }
                    return new Ledger(lots, random.nextInt(1000));
                })
                .cases(5, 30)
                .check(SealsPropertyTest::run);
    }

    private static void run(Ledger ledger) throws SQLException {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet wallet = organization.wallet("customer");
        api.put("/api/v1/wallets/" + wallet.id() + "/holder/document", Map.of("type", "cc", "number", "9990000123"))
                .expect(200);
        UUID bank = organization.account("payout_bank");
        List<UUID> entries = new ArrayList<>();
        UUID payoutEntry = null;
        UUID reversal = null;
        for (int lot : ledger.lots()) {
            for (int index = 0; index < lot; index++) {
                entries.add(organization.entry(bank, wallet.accountId(), 100_000L + index));
            }
            if (reversal == null) {
                reversal = api.post(
                                "/api/v1/entries/" + entries.getFirst() + "/reverse",
                                Map.of("description", "Reversed before its seal"),
                                Keys.fresh())
                        .expect(201)
                        .id();
                entries.add(reversal);
                entries.add(organization.entry(bank, wallet.accountId(), 1_000_000L));
                UUID destination = api.post(
                                "/api/v1/wallets/" + wallet.id() + "/payout-destinations",
                                Map.of("bankCode", "9001", "accountType", "savings", "accountNumber", "1234567890"),
                                Keys.fresh())
                        .expect(201)
                        .id();
                UUID payout = api.post(
                                "/api/v1/payouts",
                                Map.of("walletId", wallet.id(), "destinationId", destination, "amount", 150_000L),
                                Keys.fresh())
                        .expect(201)
                        .id();
                payoutEntry = TestApplication.jdbc()
                        .sql("SELECT request_entry_id FROM payouts.payouts WHERE id = :id")
                        .param("id", payout)
                        .query(UUID.class)
                        .single();
                entries.add(payoutEntry);
            }
            api.post("/api/v1/seals", null).expect(200);
        }
        assertThat(verify(api).get("intact").asBoolean())
                .as("a ledger sealed in " + ledger.lots() + " verifies")
                .isTrue();
        UUID any = entries.get(ledger.pick() % entries.size());
        for (Field field : FIELDS) {
            UUID changed = switch (field.target()) {
                case "payout" -> payoutEntry;
                case "reversal" -> reversal;
                default -> any;
            };
            String where = field.table().equals("ledger.entries")
                    ? "id = '" + changed + "'"
                    : "entry_id = '" + changed + "' AND line_no = 1";
            String keep = TestApplication.jdbc()
                    .sql("SELECT " + field.column() + "::text FROM " + field.table() + " WHERE " + where)
                    .query(String.class)
                    .single();
            alter("UPDATE " + field.table() + " SET " + field.column() + " = " + field.change() + " WHERE " + where);
            JsonNode verification = verify(api);
            String name = field.table() + "." + field.column();
            assertThat(verification.get("intact").asBoolean())
                    .as("a change of " + name + " is found")
                    .isFalse();
            List<String> named = new ArrayList<>();
            verification
                    .get("mismatches")
                    .forEach(mismatch -> named.add(mismatch.path("entryId").asString(null)));
            assertThat(named).as("the change of " + name + " names its entry").contains(changed.toString());
            alter("UPDATE " + field.table() + " SET " + field.column() + " = '" + keep.replace("'", "''") + "' WHERE "
                    + where);
            assertThat(verify(api).get("intact").asBoolean())
                    .as("put back, " + name + " verifies again")
                    .isTrue();
        }
        Invariants.hold(organization.id);
    }

    private static JsonNode verify(Api api) {
        return api.get("/api/v1/seals/verification").expect(200).json();
    }

    /** Changes a sealed row with the session's triggers off: the database refuses it any other way. */
    private static void alter(String update) throws SQLException {
        try (Connection connection = TestDatabase.connect();
                Statement statement = connection.createStatement()) {
            statement.execute("SET session_replication_role = replica");
            assertThat(statement.executeUpdate(update)).as(update).isEqualTo(1);
        }
    }
}
