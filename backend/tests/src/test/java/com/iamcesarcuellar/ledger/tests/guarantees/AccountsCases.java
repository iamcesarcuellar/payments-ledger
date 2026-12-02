package com.iamcesarcuellar.ledger.tests.guarantees;

import java.util.List;

/** The guarantees of the accounts schema: currencies, charts, accounts, holders and wallets. */
final class AccountsCases {

    private static final String CUSTOM = "organization_id = ${org} AND origin = 'custom'";
    private static final String SYSTEM_POSTING =
            "organization_id = ${org} AND origin = 'system' AND kind = 'posting' " + "AND purpose = 'capital'";
    private static final String GROUP = "organization_id = ${org} AND kind = 'group' AND code = '5000'";
    private static final String WALLET_ACCOUNT = "organization_id = ${org} AND origin = 'wallet'";
    private static final String HOLDER_WITH_DOCUMENT = "organization_id = ${org} AND document_type = 'cc'";
    private static final String HOLDER_WITHOUT_DOCUMENT = "organization_id = ${org} AND document_type IS NULL";
    /** One customer's wallet of the scenario, and its account. */
    private static final String CUSTOMER_WALLET_ID = "(SELECT min(w.id::text)::uuid FROM accounts.wallets w "
            + "JOIN accounts.holders h ON h.id = w.holder_id WHERE w.organization_id = ${org} AND h.kind = 'customer')";

    private static final String CUSTOMER_WALLET = "id = " + CUSTOMER_WALLET_ID;
    private static final String CUSTOMER_WALLET_ACCOUNT =
            "id = (SELECT w.account_id FROM accounts.wallets w WHERE w.id = " + CUSTOMER_WALLET_ID + ")";
    private static final String MERCHANT_GROUP =
            "(SELECT g.id FROM accounts.accounts g WHERE g.organization_id = ${org} "
                    + "AND g.purpose = 'merchant_wallets')";
    private static final String NEW_ACCOUNT = "'019b0000-0000-7000-8000-0000000c0002'";

    private AccountsCases() {}

    static List<Case> cases() {
        return List.of(
                Case.violates("accounts.currencies.currencies_code_iso4217", "a code in lower case")
                        .copy("accounts.currencies", "code = 'COP'", "code", "'eur'"),
                Case.violates("accounts.currencies.currencies_minor_units_range", "five decimals")
                        .copy("accounts.currencies", "code = 'COP'", "code", "'EUR'", "minor_units", "5"),
                Case.violates("accounts.currencies.currencies_minor_units_range", "negative decimals")
                        .copy("accounts.currencies", "code = 'COP'", "code", "'EUR'", "minor_units", "-1"),
                Case.accepts("accounts.currencies.currencies_minor_units_range", "no decimals and four decimals")
                        .copy("accounts.currencies", "code = 'COP'", "code", "'JPY'", "minor_units", "0")
                        .copy("accounts.currencies", "code = 'COP'", "code", "'BHX'", "minor_units", "4"),
                Case.violates("accounts.charts.charts_catalogue_version_not_negative", "a version below zero")
                        .update("accounts.charts", "organization_id = ${org}", "catalogue_version = -1"),
                Case.violates("accounts.charts.charts_last_wallet_number_not_negative", "a counter below zero")
                        .update("accounts.charts", "organization_id = ${org}", "last_wallet_number = -1"),
                Case.violates("accounts.charts.charts_keep", "a chart's creation changed")
                        .update(
                                "accounts.charts",
                                "organization_id = ${org}",
                                "created_at = created_at - interval '1 day'")
                        .state("23001"),
                Case.violates("accounts.charts.charts_keep", "a chart nothing uses yet deleted")
                        .sql("INSERT INTO identity.organizations (id, name) VALUES "
                                + "('019b0000-0000-7000-8000-0000000c4a71', 'Organization of a deleted chart')")
                        .sql("INSERT INTO accounts.charts (organization_id, catalogue_version) VALUES "
                                + "('019b0000-0000-7000-8000-0000000c4a71', 0)")
                        .delete("accounts.charts", "organization_id = '019b0000-0000-7000-8000-0000000c4a71'")
                        .state("23001"),
                Case.violates("accounts.charts.charts_no_truncate", "the charts truncated")
                        .truncate("accounts.charts")
                        .saying("accounts.charts is never truncated")
                        .state("23001"),
                Case.violates("accounts.accounts.accounts_type_known", "a type outside the five classes")
                        .update("accounts.accounts", CUSTOM, "type = 'bogus'"),
                Case.violates("accounts.accounts.accounts_kind_known", "a kind that is neither group nor posting")
                        .update("accounts.accounts", GROUP, "kind = 'bogus'"),
                Case.violates("accounts.accounts.accounts_balance_constraint_known", "an unknown balance constraint")
                        .update("accounts.accounts", CUSTOM, "balance_constraint = 'bogus'"),
                Case.violates("accounts.accounts.accounts_origin_known", "an unknown origin")
                        .update("accounts.accounts", CUSTOM, "origin = 'bogus'"),
                Case.violates("accounts.accounts.accounts_status_known", "an unknown status")
                        .update("accounts.accounts", CUSTOM, "status = 'bogus'"),
                Case.violates("accounts.accounts.accounts_name_length", "an empty name")
                        .update("accounts.accounts", CUSTOM, "name = ''"),
                Case.violates("accounts.accounts.accounts_name_length", "a name of 121 characters")
                        .update("accounts.accounts", CUSTOM, "name = repeat('a', 121)"),
                Case.accepts("accounts.accounts.accounts_name_length", "a name of 120 characters")
                        .update("accounts.accounts", CUSTOM, "name = repeat('a', 120)"),
                Case.violates("accounts.accounts.accounts_code_format", "a segment in lower case")
                        .update("accounts.accounts", CUSTOM, "code = '5000.travel'"),
                Case.violates("accounts.accounts.accounts_code_format", "a segment of 13 characters")
                        .update("accounts.accounts", CUSTOM, "code = '5000.ABCDEFGHIJKLM'"),
                Case.accepts("accounts.accounts.accounts_code_format", "a segment of 12 characters, as a new account")
                        .copy("accounts.accounts", CUSTOM, "id", "uuidv7()", "code", "'5000.ABCDEFGHIJKL'"),
                Case.violates("accounts.accounts.accounts_purpose_format", "a purpose with spaces and capitals")
                        .update("accounts.accounts", SYSTEM_POSTING, "purpose = 'Bad Purpose'"),
                Case.violates(
                                "accounts.accounts.accounts_currency_on_posting_only",
                                "a posting account with no currency")
                        .update("accounts.accounts", CUSTOM, "currency = NULL"),
                Case.violates("accounts.accounts.accounts_currency_on_posting_only", "a group with a currency")
                        .update("accounts.accounts", GROUP, "currency = 'COP'"),
                Case.violates(
                                "accounts.accounts.accounts_balance_constraint_on_posting_only",
                                "a group that may not go negative")
                        .update("accounts.accounts", GROUP, "balance_constraint = 'non_negative'"),
                Case.violates("accounts.accounts.accounts_purpose_on_system_only", "a custom account with a purpose")
                        .update("accounts.accounts", CUSTOM, "purpose = 'travel'"),
                Case.violates(
                                "accounts.accounts.accounts_four_digit_codes_are_system",
                                "a custom account with a four-digit code")
                        .update("accounts.accounts", CUSTOM, "code = '5999'"),
                Case.violates("accounts.accounts.accounts_system_always_active", "a system account closed")
                        .update("accounts.accounts", SYSTEM_POSTING, "status = 'closed', closed_at = now()"),
                Case.violates("accounts.accounts.accounts_roots_are_system", "a custom account at the root")
                        .update("accounts.accounts", CUSTOM, "parent_id = NULL"),
                Case.violates("accounts.accounts.accounts_wallet_shape", "a wallet account that is an asset")
                        .update("accounts.accounts", WALLET_ACCOUNT, "type = 'asset'"),
                Case.violates("accounts.accounts.accounts_wallet_shape", "a wallet account that may go negative")
                        .update("accounts.accounts", WALLET_ACCOUNT, "balance_constraint = 'none'"),
                Case.violates("accounts.accounts.accounts_closed_at_matches_status", "closed with no instant")
                        .update("accounts.accounts", CUSTOM, "status = 'closed'"),
                Case.violates(
                                "accounts.accounts.accounts_closed_at_matches_status",
                                "active with an instant of closing")
                        .update("accounts.accounts", CUSTOM, "closed_at = now()"),
                Case.violates("accounts.accounts.accounts_code_unique", "two accounts with one code")
                        .copy("accounts.accounts", CUSTOM, "id", "uuidv7()"),
                Case.violates("accounts.accounts.accounts_parent_key", "the key a child names, twice")
                        .without("accounts.accounts", "accounts_pkey")
                        .copy("accounts.accounts", GROUP, "code", "'5001'"),
                Case.violates("accounts.accounts.accounts_wallet_key", "the key a wallet names, twice")
                        .without("accounts.accounts", "accounts_pkey")
                        .copy("accounts.accounts", CUSTOM, "code", "'5000.OTHER'"),
                Case.violates("accounts.accounts.accounts_parent_fk", "a custom account under a wallet group")
                        .update(
                                "accounts.accounts",
                                CUSTOM,
                                "parent_id = (SELECT id FROM accounts.accounts "
                                        + "WHERE organization_id = ${org} AND purpose = 'customer_wallets')"),
                Case.violates("accounts.accounts.accounts_parent_fk", "an expense under the income group")
                        .update(
                                "accounts.accounts",
                                CUSTOM,
                                "parent_id = (SELECT id FROM accounts.accounts "
                                        + "WHERE organization_id = ${org} AND kind = 'group' AND code = '4000')"),
                Case.violates("accounts.accounts.accounts_parent_fk", "a wallet account outside the wallet groups")
                        .update(
                                "accounts.accounts",
                                WALLET_ACCOUNT,
                                "parent_id = (SELECT id FROM accounts.accounts "
                                        + "WHERE organization_id = ${org} AND kind = 'group' AND code = '2000')"),
                Case.violates(
                                "accounts.accounts.accounts_purpose_key",
                                "two system accounts of one purpose and currency")
                        .copy("accounts.accounts", SYSTEM_POSTING, "id", "uuidv7()", "code", "'3999'"),
                Case.accepts("accounts.accounts.accounts_purpose_key", "one purpose in another currency")
                        .copy(
                                "accounts.accounts",
                                SYSTEM_POSTING,
                                "id",
                                "uuidv7()",
                                "code",
                                "'3999'",
                                "currency",
                                "'USD'"),
                Case.violates("accounts.accounts.accounts_keep", "an account's code changed")
                        .update("accounts.accounts", CUSTOM, "code = '5000.CHANGED'")
                        .state("23001"),
                Case.violates("accounts.accounts.accounts_keep", "an account no entry names deleted")
                        .copy(
                                "accounts.accounts",
                                CUSTOM,
                                "id",
                                "'019b0000-0000-7000-8000-0000000acc01'",
                                "code",
                                "'5000.DELETED'")
                        .delete("accounts.accounts", "id = '019b0000-0000-7000-8000-0000000acc01'")
                        .state("23001"),
                Case.accepts("accounts.accounts.accounts_keep", "an account renamed and closed")
                        .update(
                                "accounts.accounts",
                                CUSTOM,
                                "name = 'Renamed (synthetic)', status = 'closed', "
                                        + "closed_at = now(), updated_at = now()"),
                Case.violates("accounts.accounts.accounts_no_truncate", "the accounts truncated")
                        .truncate("accounts.accounts")
                        .saying("accounts.accounts is never truncated")
                        .state("23001"),
                Case.violates("accounts.holders.holders_kind_known", "a holder that is neither customer nor merchant")
                        .update("accounts.holders", "organization_id = ${org}", "kind = 'bogus'"),
                Case.violates("accounts.holders.holders_name_length", "an empty name")
                        .update("accounts.holders", "organization_id = ${org}", "name = ''"),
                Case.violates("accounts.holders.holders_name_length", "a name with spaces around it")
                        .update("accounts.holders", "organization_id = ${org}", "name = ' ' || name"),
                Case.accepts("accounts.holders.holders_name_length", "a name of 120 characters")
                        .update("accounts.holders", "organization_id = ${org}", "name = repeat('h', 120)"),
                Case.violates("accounts.holders.holders_reference_length", "an empty reference")
                        .update("accounts.holders", HOLDER_WITHOUT_DOCUMENT, "external_reference = ''"),
                Case.violates("accounts.holders.holders_reference_length", "a reference of 65 characters")
                        .update("accounts.holders", HOLDER_WITHOUT_DOCUMENT, "external_reference = repeat('r', 65)"),
                Case.accepts(
                                "accounts.holders.holders_reference_length",
                                "a reference of 64 characters, as a new holder")
                        .copy(
                                "accounts.holders",
                                HOLDER_WITHOUT_DOCUMENT,
                                "id",
                                "uuidv7()",
                                "external_reference",
                                "repeat('r', 64)"),
                Case.violates("accounts.holders.holders_document_type_known", "a document of an unknown type")
                        .update("accounts.holders", HOLDER_WITH_DOCUMENT, "document_type = 'xx'"),
                Case.violates("accounts.holders.holders_document_complete", "a document type with no number")
                        .update("accounts.holders", HOLDER_WITHOUT_DOCUMENT, "document_type = 'cc'"),
                Case.violates("accounts.holders.holders_document_number_format", "a citizen card with letters")
                        .update("accounts.holders", HOLDER_WITH_DOCUMENT, "document_number = 'ABC'"),
                Case.violates("accounts.holders.holders_document_number_format", "a NIT without its check digit")
                        .update(
                                "accounts.holders",
                                "organization_id = ${org} AND document_type = 'nit'",
                                "document_number = '999000222'"),
                Case.violates("accounts.holders.holders_document_number_format", "a passport in lower case")
                        .update(
                                "accounts.holders",
                                "organization_id = ${org} AND document_type = 'pp'",
                                "document_number = 'synth00042'"),
                Case.violates("accounts.holders.holders_reference_unique", "two holders with one reference")
                        .copy("accounts.holders", HOLDER_WITHOUT_DOCUMENT, "id", "uuidv7()"),
                Case.violates("accounts.holders.holders_wallet_key", "the key a wallet names, twice")
                        .without("accounts.holders", "holders_pkey")
                        .copy(
                                "accounts.holders",
                                HOLDER_WITHOUT_DOCUMENT,
                                "external_reference",
                                "external_reference || '-2'"),
                Case.violates("accounts.holders.holders_document_unique", "two holders with one document")
                        .copy(
                                "accounts.holders",
                                HOLDER_WITH_DOCUMENT,
                                "id",
                                "uuidv7()",
                                "external_reference",
                                "external_reference || '-2'"),
                Case.violates("accounts.holders.holders_keep", "a customer made a merchant")
                        .update(
                                "accounts.holders",
                                "organization_id = ${org} AND kind = 'customer'",
                                "kind = 'merchant'")
                        .state("23001"),
                Case.violates("accounts.holders.holders_document_once", "a document given twice")
                        .update("accounts.holders", HOLDER_WITH_DOCUMENT, "document_number = '9990000999'")
                        .state("23001"),
                Case.accepts("accounts.holders.holders_document_once", "a missing document given")
                        .update(
                                "accounts.holders",
                                HOLDER_WITHOUT_DOCUMENT,
                                "document_type = 'ce', document_number = '9991234567', updated_at = now()"),
                Case.violates("accounts.holders.holders_no_truncate", "the holders truncated")
                        .truncate("accounts.holders")
                        .saying("accounts.holders is never truncated")
                        .state("23001"),
                Case.violates(
                                "accounts.wallets.wallets_one_per_holder_and_currency",
                                "a second wallet of a holder in COP")
                        .copy(
                                "accounts.wallets",
                                "organization_id = ${org}",
                                "id",
                                "uuidv7()",
                                "account_id",
                                "uuidv7()"),
                Case.violates("accounts.wallets.wallets_account_unique", "two wallets on one account")
                        .copy("accounts.wallets", "organization_id = ${org}", "id", "uuidv7()", "currency", "'USD'"),
                Case.violates("accounts.wallets.wallets_organization_key", "the key a payment names, twice")
                        .without("accounts.wallets", "wallets_pkey")
                        .copy(
                                "accounts.wallets",
                                "organization_id = ${org}",
                                "currency",
                                "'USD'",
                                "account_id",
                                "uuidv7()"),
                Case.violates("accounts.wallets.wallets_holder_fk", "a wallet of a holder that does not exist")
                        .update("accounts.wallets", "organization_id = ${org}", "holder_id = uuidv7()"),
                Case.violates("accounts.wallets.wallets_account_fk", "a wallet on an account that does not exist")
                        .update("accounts.wallets", "organization_id = ${org}", "account_id = uuidv7()"),
                Case.violates("accounts.wallets.wallets_account_fk", "a wallet on a system account")
                        .update(
                                "accounts.wallets",
                                "organization_id = ${org}",
                                "account_id = (SELECT id FROM accounts.accounts " + "WHERE " + SYSTEM_POSTING + ")"),
                Case.violates("accounts.wallets.wallets_keep", "a wallet's creation changed")
                        .update(
                                "accounts.wallets",
                                "organization_id = ${org}",
                                "created_at = created_at - interval '1 day'")
                        .state("23001"),
                Case.violates("accounts.wallets.wallets_no_truncate", "the wallets truncated")
                        .truncate("accounts.wallets")
                        .saying("accounts.wallets is never truncated")
                        .state("23001"),
                Case.violates("accounts.accounts.accounts_wallet_has_its_wallet", "a wallet account with no wallet")
                        .copy("accounts.accounts", CUSTOMER_WALLET_ACCOUNT, "id", NEW_ACCOUNT, "code", "code || '.9Z'")
                        .deferred(),
                Case.accepts("accounts.accounts.accounts_wallet_has_its_wallet", "a wallet account with its wallet")
                        .copy(
                                "accounts.accounts",
                                CUSTOMER_WALLET_ACCOUNT,
                                "id",
                                NEW_ACCOUNT,
                                "code",
                                "code || '.9Z'",
                                "currency",
                                "'USD'")
                        .copy(
                                "accounts.wallets",
                                CUSTOMER_WALLET,
                                "id",
                                "uuidv7()",
                                "account_id",
                                NEW_ACCOUNT,
                                "currency",
                                "'USD'")
                        .deferred(),
                Case.violates("accounts.wallets.wallets_in_their_holder_group", "a customer's wallet with merchants")
                        .copy(
                                "accounts.accounts",
                                CUSTOMER_WALLET_ACCOUNT,
                                "id",
                                NEW_ACCOUNT,
                                "code",
                                "code || '.9Z'",
                                "currency",
                                "'USD'",
                                "parent_id",
                                MERCHANT_GROUP)
                        .copy(
                                "accounts.wallets",
                                CUSTOMER_WALLET,
                                "id",
                                "uuidv7()",
                                "account_id",
                                NEW_ACCOUNT,
                                "currency",
                                "'USD'"),
                Case.accepts("accounts.wallets.wallets_in_their_holder_group", "a customer's wallet with customers")
                        .copy(
                                "accounts.accounts",
                                CUSTOMER_WALLET_ACCOUNT,
                                "id",
                                NEW_ACCOUNT,
                                "code",
                                "code || '.9Z'",
                                "currency",
                                "'USD'")
                        .copy(
                                "accounts.wallets",
                                CUSTOMER_WALLET,
                                "id",
                                "uuidv7()",
                                "account_id",
                                NEW_ACCOUNT,
                                "currency",
                                "'USD'"));
    }
}
