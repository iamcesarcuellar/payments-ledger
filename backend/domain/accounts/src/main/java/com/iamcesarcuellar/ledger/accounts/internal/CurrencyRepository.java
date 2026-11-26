package com.iamcesarcuellar.ledger.accounts.internal;

import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Currencies are reference data shared by every organization, added only by migrations. */
@Repository
public class CurrencyRepository {

    /** A currency and the number of decimal places of its minor unit: amounts are integers of that unit. */
    public record CurrencyView(String code, int minorUnits) {
    }

    private final JdbcClient jdbc;

    public CurrencyRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<CurrencyView> list() {
        return jdbc.sql("SELECT code, minor_units FROM accounts.currencies ORDER BY code")
                .query((rs, row) -> new CurrencyView(rs.getString("code"), rs.getInt("minor_units")))
                .list();
    }

    public boolean exists(String code) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM accounts.currencies WHERE code = :code)")
                .param("code", code)
                .query(Boolean.class)
                .single();
    }
}
