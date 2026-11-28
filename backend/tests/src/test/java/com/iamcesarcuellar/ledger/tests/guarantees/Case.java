package com.iamcesarcuellar.ledger.tests.guarantees;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * One try at a guarantee of the database (ADR 128): statements in SQL against the test database, in a transaction
 * that is always rolled back. A violation names the guarantee it must meet and is passed only when the database refuses
 * it with that very guarantee (the constraint or index it reports, or the trigger's function in the error's context); an
 * edge shows that a value on the border of a rule is accepted. Rows are taken from the scenario (${org} is its
 * organization, ${name} one of its identifiers) and copied with one change, so that the change alone is what is tried.
 */
final class Case {

    /** One statement: written as it is, or the copy of a row of a table with some columns changed. */
    sealed interface Step permits Raw, Copy {
    }

    record Raw(String sql) implements Step {
    }

    record Copy(String table, String where, Map<String, String> sets) implements Step {
    }

    final String guarantee;
    final String description;
    final boolean violation;
    final List<Step> steps = new ArrayList<>();
    boolean deferred;
    String state;
    String saying;

    private Case(String guarantee, String description, boolean violation) {
        this.guarantee = guarantee;
        this.description = description;
        this.violation = violation;
    }

    /** A violation of the guarantee {@code schema.table.name}, which the database must refuse with it. */
    static Case violates(String guarantee, String description) {
        return new Case(guarantee, description, true);
    }

    /** A value on the border of the guarantee's rule, which the database must accept. */
    static Case accepts(String guarantee, String description) {
        return new Case(guarantee, description, false);
    }

    /** Inserts a copy of one row of the table that meets {@code where}, with these columns set to these expressions. */
    Case copy(String table, String where, String... columnsAndExpressions) {
        Map<String, String> sets = new LinkedHashMap<>();
        for (int index = 0; index < columnsAndExpressions.length; index += 2) {
            sets.put(columnsAndExpressions[index], columnsAndExpressions[index + 1]);
        }
        steps.add(new Copy(table, where, sets));
        return this;
    }

    /** Updates one row of the table that meets {@code where}. */
    Case update(String table, String where, String set) {
        steps.add(new Raw("UPDATE " + table + " SET " + set + " WHERE ctid = (SELECT ctid FROM " + table + " WHERE " + where
                + " LIMIT 1)"));
        return this;
    }

    /** Deletes one row of the table that meets {@code where}. */
    Case delete(String table, String where) {
        steps.add(new Raw("DELETE FROM " + table + " WHERE ctid = (SELECT ctid FROM " + table + " WHERE " + where
                + " LIMIT 1)"));
        return this;
    }

    Case truncate(String table) {
        steps.add(new Raw("TRUNCATE " + table + " CASCADE"));
        return this;
    }

    Case sql(String statement) {
        steps.add(new Raw(statement));
        return this;
    }

    /** The guarantee is checked when the transaction commits: the case asks for every deferred check at its end. */
    Case deferred() {
        this.deferred = true;
        return this;
    }

    /** The SQLSTATE the trigger raises (restrict_violation 23001 or check_violation 23514). */
    Case state(String sqlState) {
        this.state = sqlState;
        return this;
    }

    /** The refusal's message must also say this (for functions that several tables share). */
    Case saying(String text) {
        this.saying = text;
        return this;
    }

    /**
     * Drops, inside the case's transaction (rolled back with it), constraints whose index would refuse the copy first: a
     * key that only exists as the target of composite foreign keys repeats the primary key's columns and more, so a
     * duplicate of it is always a duplicate of the primary key too; without the primary key, the key alone must refuse it.
     */
    Case without(String table, String... constraints) {
        for (String constraint : constraints) {
            steps.add(new Raw("ALTER TABLE " + table + " DROP CONSTRAINT " + constraint + " CASCADE"));
        }
        return this;
    }

    @Override
    public String toString() {
        return (violation ? "refuses " : "accepts ") + guarantee + ": " + description;
    }
}
