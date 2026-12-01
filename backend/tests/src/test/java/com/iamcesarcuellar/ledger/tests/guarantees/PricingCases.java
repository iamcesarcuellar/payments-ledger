package com.iamcesarcuellar.ledger.tests.guarantees;

import java.util.List;

/** The guarantees of the pricing schema: fees, VAT, withholdings, release delays and the charges of each payment. */
final class PricingCases {

    private static final String DEFAULT = "organization_id = ${org} AND wallet_id IS NULL";
    private static final String ORG = "organization_id = ${org}";
    private static final String RULE = "id = ${withholdingRule}";
    private static final String RULE_VERSION = "rule_id = ${withholdingRule}";
    private static final String CUSTOMER = "payment_id = ${customerPayment}";
    private static final String MERCHANT = "payment_id = ${merchantPayment}";
    private static final String RETURNED = "payment_id = ${returnedPayment}";
    private static final String FEE_LINE = MERCHANT + " AND concept = 'fee'";
    private static final String VAT_LINE = MERCHANT + " AND concept = 'vat'";
    private static final String WITHHOLDING_LINE = MERCHANT + " AND concept = 'withholding'";
    private static final String MOVED = "effective_from = effective_from + interval '1 second'";
    /** Identifiers no row has: versions, each with an instant of its own, a rule, a payment and an organization. */
    private static final String VERSION = "'019b0000-0000-7000-8000-0000000b0001'";

    private static final String VERSION_AT = "uuid_extract_timestamp(" + VERSION + ")";
    private static final String OTHER_VERSION = "'019b0001-0000-7000-8000-0000000b0002'";
    private static final String OTHER_VERSION_AT = "uuid_extract_timestamp(" + OTHER_VERSION + ")";
    private static final String NEW_RULE = "'019b0002-0000-7000-8000-0000000b0003'";
    private static final String NEW_RULE_AT = "uuid_extract_timestamp(" + NEW_RULE + ")";
    private static final String NEW_PAYMENT = "'019b0000-0000-7000-8000-0000000c4a01'";
    private static final String AGENTLESS_ORG = "'019b0000-0000-7000-8000-0000000a9e01'";
    /** An identifier of version 4, which carries no instant. */
    private static final String VERSION_4 = "'6f1c2a3b-4d5e-4f60-8a7b-9c0d1e2f3a4b'";
    /** Ten new identifiers of one instant, as the rows of a subquery. */
    private static final String TEN_RULES = "(SELECT ('019b0003-0000-7000-8000-' || lpad(to_hex(n), 12, '0'))"
            + "::uuid AS id FROM generate_series(1, 10) n) fresh";

    private PricingCases() {}

    static List<Case> cases() {
        return List.of(
                Case.violates("pricing.fee_tariffs.fee_tariffs_bounds_in_order", "a minimum above the maximum")
                        .update("pricing.fee_tariffs", DEFAULT, "minimum_amount = 5000, maximum_amount = 4999"),
                Case.violates("pricing.fee_tariffs.fee_tariffs_effective_from_is_id_time", "an instant moved")
                        .update("pricing.fee_tariffs", DEFAULT, MOVED),
                Case.violates("pricing.fee_tariffs.fee_tariffs_effective_from_is_id_time", "a version 4 identifier")
                        .copy("pricing.fee_tariffs", DEFAULT, "id", VERSION_4),
                Case.violates("pricing.fee_tariffs.fee_tariffs_fixed_range", "a negative fixed amount")
                        .update("pricing.fee_tariffs", DEFAULT, "fixed_amount = -1"),
                Case.violates("pricing.fee_tariffs.fee_tariffs_fixed_range", "a fixed amount of 10^15")
                        .update("pricing.fee_tariffs", DEFAULT, "fixed_amount = 1000000000000000"),
                Case.violates("pricing.fee_tariffs.fee_tariffs_maximum_range", "a maximum of 10^15")
                        .update("pricing.fee_tariffs", DEFAULT, "maximum_amount = 1000000000000000"),
                Case.violates("pricing.fee_tariffs.fee_tariffs_minimum_range", "a negative minimum")
                        .update("pricing.fee_tariffs", DEFAULT, "minimum_amount = -1"),
                Case.violates("pricing.fee_tariffs.fee_tariffs_rail_known", "a rail that does not exist")
                        .update("pricing.fee_tariffs", DEFAULT, "rail = 'batch'"),
                Case.violates("pricing.fee_tariffs.fee_tariffs_rate_range", "a rate above 100 %")
                        .update("pricing.fee_tariffs", DEFAULT, "rate = 100001"),
                Case.violates("pricing.fee_tariffs.fee_tariffs_rate_range", "a negative rate")
                        .update("pricing.fee_tariffs", DEFAULT, "rate = -1"),
                Case.accepts("pricing.fee_tariffs.fee_tariffs_rate_range", "rates of 0 and 100 %, as new versions")
                        .copy("pricing.fee_tariffs", DEFAULT, "id", VERSION, "effective_from", VERSION_AT, "rate", "0")
                        .copy(
                                "pricing.fee_tariffs",
                                DEFAULT,
                                "id",
                                OTHER_VERSION,
                                "effective_from",
                                OTHER_VERSION_AT,
                                "rate",
                                "100000"),
                Case.violates("pricing.fee_tariffs.fee_tariffs_shape", "a tariff switched off with its price")
                        .update("pricing.fee_tariffs", DEFAULT, "enabled = false"),
                Case.violates("pricing.fee_tariffs.fee_tariffs_shape", "an enabled tariff with no rate")
                        .update("pricing.fee_tariffs", DEFAULT, "rate = NULL"),
                Case.violates("pricing.fee_tariffs.fee_tariffs_organization_key", "the key a charge names, twice")
                        .without("pricing.fee_tariffs", "fee_tariffs_pkey")
                        .copy("pricing.fee_tariffs", DEFAULT),
                Case.violates("pricing.fee_tariffs.fee_tariffs_series", "two versions of one series at one instant")
                        .copy("pricing.fee_tariffs", DEFAULT, "id", "pg_temp.id_like(id)"),
                Case.violates("pricing.fee_tariffs.fee_tariffs_wallet_fk", "a wallet that does not exist")
                        .update("pricing.fee_tariffs", DEFAULT, "wallet_id = uuidv7()"),
                Case.violates("pricing.fee_tariffs.fee_tariffs_keep", "a price changed in place")
                        .update("pricing.fee_tariffs", DEFAULT, "rate = 1300")
                        .state("23001"),
                Case.violates("pricing.fee_tariffs.fee_tariffs_keep", "a version no charge names, deleted")
                        .delete("pricing.fee_tariffs", DEFAULT)
                        .state("23001"),
                Case.violates("pricing.fee_tariffs.fee_tariffs_no_truncate", "the tariffs truncated")
                        .truncate("pricing.fee_tariffs")
                        .state("23001")
                        .saying("pricing.fee_tariffs is never truncated"),
                Case.violates("pricing.vat_rates.vat_rates_effective_from_is_id_time", "an instant moved")
                        .update("pricing.vat_rates", ORG, MOVED),
                Case.violates("pricing.vat_rates.vat_rates_effective_from_is_id_time", "a version 4 identifier")
                        .copy("pricing.vat_rates", ORG, "id", VERSION_4),
                Case.violates("pricing.vat_rates.vat_rates_rate_range", "a rate above 100 %")
                        .update("pricing.vat_rates", ORG, "rate = 100001"),
                Case.violates("pricing.vat_rates.vat_rates_rate_range", "a negative rate")
                        .update("pricing.vat_rates", ORG, "rate = -1"),
                Case.accepts("pricing.vat_rates.vat_rates_rate_range", "rates of 0 and 100 %, as new versions")
                        .copy("pricing.vat_rates", ORG, "id", VERSION, "effective_from", VERSION_AT, "rate", "0")
                        .copy(
                                "pricing.vat_rates",
                                ORG,
                                "id",
                                OTHER_VERSION,
                                "effective_from",
                                OTHER_VERSION_AT,
                                "rate",
                                "100000"),
                Case.violates("pricing.vat_rates.vat_rates_series", "two versions at one instant")
                        .copy("pricing.vat_rates", ORG, "id", "pg_temp.id_like(id)"),
                Case.violates("pricing.vat_rates.vat_rates_organization_key", "the key a charge names, twice")
                        .without("pricing.vat_rates", "vat_rates_pkey", "vat_rates_series")
                        .copy("pricing.vat_rates", ORG),
                Case.violates("pricing.vat_rates.vat_rates_keep", "a rate changed in place")
                        .update("pricing.vat_rates", ORG, "rate = 16000")
                        .state("23001"),
                Case.violates("pricing.vat_rates.vat_rates_keep", "a version no charge names, deleted")
                        .copy("pricing.vat_rates", ORG, "id", VERSION, "effective_from", VERSION_AT)
                        .delete("pricing.vat_rates", "id = " + VERSION)
                        .state("23001"),
                Case.violates("pricing.vat_rates.vat_rates_no_truncate", "the rates truncated")
                        .truncate("pricing.vat_rates")
                        .state("23001")
                        .saying("pricing.vat_rates is never truncated"),
                Case.violates("pricing.withholding_agents.withholding_agents_address_length", "an empty address")
                        .update("pricing.withholding_agents", ORG, "address = ''"),
                Case.violates("pricing.withholding_agents.withholding_agents_address_length", "a padded address")
                        .update("pricing.withholding_agents", ORG, "address = address || ' '"),
                Case.violates("pricing.withholding_agents.withholding_agents_city_length", "an empty city")
                        .update("pricing.withholding_agents", ORG, "city = ''"),
                Case.violates("pricing.withholding_agents.withholding_agents_city_length", "a city of 101 characters")
                        .update("pricing.withholding_agents", ORG, "city = repeat('c', 101)"),
                Case.violates(
                                "pricing.withholding_agents.withholding_agents_effective_from_is_id_time",
                                "an instant moved")
                        .update("pricing.withholding_agents", ORG, MOVED),
                Case.violates(
                                "pricing.withholding_agents.withholding_agents_effective_from_is_id_time",
                                "a version 4 identifier")
                        .copy("pricing.withholding_agents", ORG, "id", VERSION_4),
                Case.violates("pricing.withholding_agents.withholding_agents_legal_name_length", "an empty legal name")
                        .update("pricing.withholding_agents", ORG, "legal_name = ''"),
                Case.violates("pricing.withholding_agents.withholding_agents_legal_name_length", "a padded legal name")
                        .update("pricing.withholding_agents", ORG, "legal_name = legal_name || ' '"),
                Case.violates("pricing.withholding_agents.withholding_agents_nit_format", "a NIT with no check digit")
                        .update("pricing.withholding_agents", ORG, "nit = '999000111'"),
                Case.violates("pricing.withholding_agents.withholding_agents_nit_format", "a NIT with dots")
                        .update("pricing.withholding_agents", ORG, "nit = '999.000.111-4'"),
                Case.violates("pricing.withholding_agents.withholding_agents_series", "two versions at one instant")
                        .copy("pricing.withholding_agents", ORG, "id", "pg_temp.id_like(id)"),
                Case.violates("pricing.withholding_agents.withholding_agents_keep", "an agent renamed in place")
                        .update("pricing.withholding_agents", ORG, "legal_name = 'Renamed agent SAS'")
                        .state("23001"),
                Case.violates("pricing.withholding_agents.withholding_agents_keep", "a version deleted")
                        .delete("pricing.withholding_agents", ORG)
                        .state("23001"),
                Case.violates("pricing.withholding_agents.withholding_agents_no_truncate", "the agents truncated")
                        .truncate("pricing.withholding_agents")
                        .state("23001")
                        .saying("pricing.withholding_agents is never truncated"),
                Case.violates("pricing.withholding_rules.withholding_rules_created_at_is_id_time", "a creation moved")
                        .update("pricing.withholding_rules", RULE, "created_at = created_at + interval '1 second'"),
                Case.violates(
                                "pricing.withholding_rules.withholding_rules_created_at_is_id_time",
                                "a version 4 identifier")
                        .copy("pricing.withholding_rules", RULE, "id", VERSION_4),
                Case.violates("pricing.withholding_rules.withholding_rules_tax_known", "a tax that does not exist")
                        .update("pricing.withholding_rules", RULE, "tax = 'stamp'"),
                Case.violates("pricing.withholding_rules.withholding_rules_organization_key", "the rule's key, twice")
                        .without("pricing.withholding_rules", "withholding_rules_pkey")
                        .copy("pricing.withholding_rules", RULE),
                Case.violates("pricing.withholding_rules.withholding_rules_keep", "a rule's tax changed")
                        .update("pricing.withholding_rules", RULE, "tax = 'vat'")
                        .state("23001"),
                Case.violates("pricing.withholding_rules.withholding_rules_keep", "a rule no version names, deleted")
                        .copy("pricing.withholding_rules", RULE, "id", NEW_RULE, "created_at", NEW_RULE_AT)
                        .delete("pricing.withholding_rules", "id = " + NEW_RULE)
                        .state("23001"),
                Case.violates("pricing.withholding_rules.withholding_rules_no_truncate", "the rules truncated")
                        .truncate("pricing.withholding_rules")
                        .state("23001")
                        .saying("pricing.withholding_rules is never truncated"),
                Case.violates(
                                "pricing.withholding_rule_versions.withholding_rule_versions_effective_from_is_id_time",
                                "an instant moved")
                        .update("pricing.withholding_rule_versions", RULE_VERSION, MOVED),
                Case.violates(
                                "pricing.withholding_rule_versions.withholding_rule_versions_effective_from_is_id_time",
                                "a version 4 identifier")
                        .copy("pricing.withholding_rule_versions", RULE_VERSION, "id", VERSION_4),
                Case.violates(
                                "pricing.withholding_rule_versions.withholding_rule_versions_name_length",
                                "an empty name")
                        .update("pricing.withholding_rule_versions", RULE_VERSION, "name = ''"),
                Case.violates(
                                "pricing.withholding_rule_versions.withholding_rule_versions_name_length",
                                "a name of 121 characters")
                        .update("pricing.withholding_rule_versions", RULE_VERSION, "name = repeat('w', 121)"),
                Case.violates(
                                "pricing.withholding_rule_versions.withholding_rule_versions_rate_range",
                                "a rate of nothing")
                        .update("pricing.withholding_rule_versions", RULE_VERSION, "rate = 0"),
                Case.violates(
                                "pricing.withholding_rule_versions.withholding_rule_versions_rate_range",
                                "a rate above 100 %")
                        .update("pricing.withholding_rule_versions", RULE_VERSION, "rate = 100001"),
                Case.accepts(
                                "pricing.withholding_rule_versions.withholding_rule_versions_rate_range",
                                "rates of 0.001 % and 100 %, as new versions")
                        .copy(
                                "pricing.withholding_rule_versions",
                                RULE_VERSION,
                                "id",
                                VERSION,
                                "effective_from",
                                VERSION_AT,
                                "rate",
                                "1")
                        .copy(
                                "pricing.withholding_rule_versions",
                                RULE_VERSION,
                                "id",
                                OTHER_VERSION,
                                "effective_from",
                                OTHER_VERSION_AT,
                                "rate",
                                "100000"),
                Case.violates(
                                "pricing.withholding_rule_versions.withholding_rule_versions_series",
                                "two versions of one rule at one instant")
                        .copy("pricing.withholding_rule_versions", RULE_VERSION, "id", "pg_temp.id_like(id)"),
                Case.violates(
                                "pricing.withholding_rule_versions.withholding_rule_versions_charge_key",
                                "the key a charge names, twice")
                        .without(
                                "pricing.withholding_rule_versions",
                                "withholding_rule_versions_pkey",
                                "withholding_rule_versions_series")
                        .copy("pricing.withholding_rule_versions", RULE_VERSION),
                Case.violates("pricing.withholding_rule_versions.withholding_rule_versions_rule_fk", "an unknown rule")
                        .copy(
                                "pricing.withholding_rule_versions",
                                RULE_VERSION,
                                "id",
                                "pg_temp.id_like(id)",
                                "rule_id",
                                "uuidv7()"),
                Case.violates(
                                "pricing.withholding_rule_versions.withholding_rule_versions_checked",
                                "a rule switched on with no agent details")
                        .sql("INSERT INTO identity.organizations (id, name) VALUES (" + AGENTLESS_ORG
                                + ", 'Organization with no withholding agent')")
                        .copy(
                                "identity.memberships",
                                "organization_id = ${org} AND role = 'owner'",
                                "id",
                                "uuidv7()",
                                "organization_id",
                                AGENTLESS_ORG)
                        .copy(
                                "pricing.withholding_rules",
                                RULE,
                                "id",
                                NEW_RULE,
                                "organization_id",
                                AGENTLESS_ORG,
                                "created_at",
                                NEW_RULE_AT)
                        .copy(
                                "pricing.withholding_rule_versions",
                                RULE_VERSION,
                                "id",
                                VERSION,
                                "organization_id",
                                AGENTLESS_ORG,
                                "rule_id",
                                NEW_RULE,
                                "effective_from",
                                VERSION_AT)
                        .deferred()
                        .state("23514"),
                Case.violates("pricing.withholding_rule_versions.withholding_rule_versions_checked", "eleven rules on")
                        .sql("INSERT INTO pricing.withholding_rules (id, organization_id, tax, created_by, "
                                + "created_at) SELECT id, ${org}, 'ica', id, uuid_extract_timestamp(id) FROM "
                                + TEN_RULES)
                        .sql("INSERT INTO pricing.withholding_rule_versions (id, organization_id, rule_id, name, "
                                + "rate, enabled, created_by, effective_from) SELECT pg_temp.id_like(id), ${org}, "
                                + "id, 'Synthetic rule', 1, true, id, uuid_extract_timestamp(id) FROM " + TEN_RULES)
                        .deferred()
                        .state("23514"),
                Case.violates(
                                "pricing.withholding_rule_versions.withholding_rule_versions_checked",
                                "rules on adding up to more than 100 %")
                        .copy("pricing.withholding_rules", RULE, "id", NEW_RULE, "created_at", NEW_RULE_AT)
                        .copy(
                                "pricing.withholding_rule_versions",
                                RULE_VERSION,
                                "id",
                                VERSION,
                                "rule_id",
                                NEW_RULE,
                                "effective_from",
                                VERSION_AT,
                                "rate",
                                "100000")
                        .deferred()
                        .state("23514"),
                Case.violates("pricing.withholding_rule_versions.withholding_rule_versions_keep", "a rate changed")
                        .update("pricing.withholding_rule_versions", RULE_VERSION, "rate = 2000")
                        .state("23001"),
                Case.violates("pricing.withholding_rule_versions.withholding_rule_versions_keep", "a version deleted")
                        .copy(
                                "pricing.withholding_rule_versions",
                                RULE_VERSION,
                                "id",
                                VERSION,
                                "effective_from",
                                VERSION_AT)
                        .delete("pricing.withholding_rule_versions", "id = " + VERSION)
                        .state("23001"),
                Case.violates(
                                "pricing.withholding_rule_versions.withholding_rule_versions_no_truncate",
                                "the versions truncated")
                        .truncate("pricing.withholding_rule_versions")
                        .state("23001")
                        .saying("pricing.withholding_rule_versions is never truncated"),
                Case.violates("pricing.release_delays.release_delays_effective_from_is_id_time", "an instant moved")
                        .update("pricing.release_delays", DEFAULT, MOVED),
                Case.violates(
                                "pricing.release_delays.release_delays_effective_from_is_id_time",
                                "a version 4 identifier")
                        .copy("pricing.release_delays", DEFAULT, "id", VERSION_4),
                Case.violates("pricing.release_delays.release_delays_range", "a delay of 59 seconds")
                        .update("pricing.release_delays", DEFAULT, "delay_seconds = 59"),
                Case.violates("pricing.release_delays.release_delays_range", "a delay of 30 days and a second")
                        .update("pricing.release_delays", DEFAULT, "delay_seconds = 2592001"),
                Case.accepts("pricing.release_delays.release_delays_range", "no delay, as a new version")
                        .copy(
                                "pricing.release_delays",
                                DEFAULT,
                                "id",
                                VERSION,
                                "effective_from",
                                VERSION_AT,
                                "delay_seconds",
                                "0"),
                Case.accepts("pricing.release_delays.release_delays_range", "a minute and 30 days, as new versions")
                        .copy(
                                "pricing.release_delays",
                                DEFAULT,
                                "id",
                                VERSION,
                                "effective_from",
                                VERSION_AT,
                                "delay_seconds",
                                "60")
                        .copy(
                                "pricing.release_delays",
                                DEFAULT,
                                "id",
                                OTHER_VERSION,
                                "effective_from",
                                OTHER_VERSION_AT,
                                "delay_seconds",
                                "2592000"),
                Case.violates("pricing.release_delays.release_delays_shape", "an enabled delay with no seconds")
                        .update("pricing.release_delays", DEFAULT, "delay_seconds = NULL"),
                Case.violates("pricing.release_delays.release_delays_shape", "the default switched off")
                        .update("pricing.release_delays", DEFAULT, "enabled = false, delay_seconds = NULL"),
                Case.violates("pricing.release_delays.release_delays_organization_key", "the key a charge names")
                        .without("pricing.release_delays", "release_delays_pkey")
                        .copy("pricing.release_delays", DEFAULT),
                Case.violates("pricing.release_delays.release_delays_series", "two versions at one instant")
                        .copy("pricing.release_delays", DEFAULT, "id", "pg_temp.id_like(id)"),
                Case.violates("pricing.release_delays.release_delays_wallet_fk", "a wallet that does not exist")
                        .update("pricing.release_delays", DEFAULT, "wallet_id = uuidv7()"),
                Case.violates("pricing.release_delays.release_delays_keep", "a delay changed in place")
                        .update("pricing.release_delays", DEFAULT, "delay_seconds = 7200")
                        .state("23001"),
                Case.violates("pricing.release_delays.release_delays_keep", "a version no charge names, deleted")
                        .delete("pricing.release_delays", DEFAULT)
                        .state("23001"),
                Case.violates("pricing.release_delays.release_delays_no_truncate", "the delays truncated")
                        .truncate("pricing.release_delays")
                        .state("23001")
                        .saying("pricing.release_delays is never truncated"),
                Case.violates("pricing.payment_charges.payment_charges_amount_range", "a payment of nothing")
                        .update("pricing.payment_charges", CUSTOMER, "amount = 0"),
                Case.violates("pricing.payment_charges.payment_charges_amount_range", "an amount of 10^15")
                        .update("pricing.payment_charges", CUSTOMER, "amount = 1000000000000000"),
                Case.violates("pricing.payment_charges.payment_charges_count_range", "thirteen charges")
                        .update("pricing.payment_charges", MERCHANT, "charge_count = 13"),
                Case.violates("pricing.payment_charges.payment_charges_count_range", "a negative count")
                        .update("pricing.payment_charges", CUSTOMER, "charge_count = -1"),
                Case.accepts("pricing.payment_charges.payment_charges_count_range", "no charges and twelve")
                        .copy("pricing.payment_charges", MERCHANT, "payment_id", "uuidv7()", "charge_count", "0")
                        .copy("pricing.payment_charges", MERCHANT, "payment_id", "uuidv7()", "charge_count", "12"),
                Case.violates("pricing.payment_charges.payment_charges_currency", "a payment in dollars")
                        .update("pricing.payment_charges", CUSTOMER, "currency = 'USD'"),
                Case.violates("pricing.payment_charges.payment_charges_customers_pay_nothing", "a customer charged")
                        .update("pricing.payment_charges", CUSTOMER, "charge_count = 1"),
                Case.violates("pricing.payment_charges.payment_charges_customers_pay_nothing", "a customer held apart")
                        .update("pricing.payment_charges", CUSTOMER, "release_delay_seconds = 3600"),
                Case.violates("pricing.payment_charges.payment_charges_holder_kind_known", "an unknown kind of holder")
                        .update("pricing.payment_charges", CUSTOMER, "holder_kind = 'company'"),
                Case.violates("pricing.payment_charges.payment_charges_net_range", "a net above the amount")
                        .update("pricing.payment_charges", CUSTOMER, "net_amount = amount + 1"),
                Case.violates("pricing.payment_charges.payment_charges_net_range", "a negative net")
                        .update("pricing.payment_charges", CUSTOMER, "net_amount = -1"),
                Case.violates("pricing.payment_charges.payment_charges_rail_known", "a rail that does not exist")
                        .update("pricing.payment_charges", CUSTOMER, "rail = 'batch'"),
                Case.violates("pricing.payment_charges.payment_charges_release_range", "59 seconds apart")
                        .update("pricing.payment_charges", MERCHANT, "release_delay_seconds = 59"),
                Case.violates("pricing.payment_charges.payment_charges_release_range", "30 days and a second apart")
                        .update("pricing.payment_charges", MERCHANT, "release_delay_seconds = 2592001"),
                Case.accepts("pricing.payment_charges.payment_charges_release_range", "a minute and 30 days apart")
                        .copy(
                                "pricing.payment_charges",
                                MERCHANT,
                                "payment_id",
                                "uuidv7()",
                                "release_delay_seconds",
                                "60")
                        .copy(
                                "pricing.payment_charges",
                                MERCHANT,
                                "payment_id",
                                "uuidv7()",
                                "release_delay_seconds",
                                "2592000"),
                Case.violates("pricing.payment_charges.payment_charges_undone", "undone by no one")
                        .update("pricing.payment_charges", CUSTOMER, "undone_at = credited_at"),
                Case.violates("pricing.payment_charges.payment_charges_undone", "undone before it was credited")
                        .update(
                                "pricing.payment_charges",
                                CUSTOMER,
                                "undone_at = credited_at - interval '1 second', undone_by = uuidv7()"),
                Case.violates("pricing.payment_charges.payment_charges_line_key", "the key the lines name, twice")
                        .without("pricing.payment_charges", "payment_charges_pkey")
                        .copy("pricing.payment_charges", CUSTOMER),
                Case.violates("pricing.payment_charges.payment_charges_wallet_fk", "a wallet that does not exist")
                        .update("pricing.payment_charges", CUSTOMER, "wallet_id = uuidv7()"),
                Case.violates("pricing.payment_charges.payment_charges_release_delay_fk", "an unknown delay")
                        .update("pricing.payment_charges", MERCHANT, "release_delay_id = uuidv7()"),
                Case.violates("pricing.payment_charges.payment_charges_checked", "fewer lines than the count")
                        .copy("pricing.payment_charges", MERCHANT, "payment_id", "uuidv7()")
                        .deferred()
                        .state("23514"),
                Case.violates("pricing.payment_charges.payment_charges_checked", "two fees")
                        .copy(
                                "pricing.payment_charges",
                                MERCHANT,
                                "payment_id",
                                NEW_PAYMENT,
                                "charge_count",
                                "2",
                                "net_amount",
                                "amount - 18000")
                        .copy("pricing.payment_charge_lines", FEE_LINE, "payment_id", NEW_PAYMENT, "charge_count", "2")
                        .copy(
                                "pricing.payment_charge_lines",
                                FEE_LINE,
                                "payment_id",
                                NEW_PAYMENT,
                                "charge_count",
                                "2",
                                "line_no",
                                "2")
                        .deferred()
                        .state("23514"),
                Case.violates("pricing.payment_charges.payment_charges_checked", "a VAT with no fee")
                        .copy(
                                "pricing.payment_charges",
                                MERCHANT,
                                "payment_id",
                                NEW_PAYMENT,
                                "charge_count",
                                "1",
                                "net_amount",
                                "amount - 1710")
                        .copy(
                                "pricing.payment_charge_lines",
                                VAT_LINE,
                                "payment_id",
                                NEW_PAYMENT,
                                "charge_count",
                                "1",
                                "line_no",
                                "1")
                        .deferred()
                        .state("23514"),
                Case.violates("pricing.payment_charges.payment_charges_checked", "an amount not net plus charges")
                        .copy(
                                "pricing.payment_charges",
                                CUSTOMER,
                                "payment_id",
                                "uuidv7()",
                                "net_amount",
                                "net_amount - 1")
                        .deferred()
                        .state("23514"),
                Case.violates("pricing.payment_charges.payment_charges_keep", "a payment's credit moved")
                        .update("pricing.payment_charges", CUSTOMER, "credited_at = credited_at - interval '1 day'")
                        .state("23001"),
                Case.violates("pricing.payment_charges.payment_charges_keep", "a payment's charges deleted")
                        .delete("pricing.payment_charges", CUSTOMER)
                        .state("23001"),
                Case.violates("pricing.payment_charges.payment_charges_undone_once", "charges undone twice")
                        .update("pricing.payment_charges", RETURNED, "undone_at = undone_at + interval '1 second'")
                        .state("23001"),
                Case.accepts("pricing.payment_charges.payment_charges_undone_once", "charges undone once")
                        .update(
                                "pricing.payment_charges",
                                CUSTOMER,
                                "undone_at = credited_at + interval '1 minute', undone_by = uuidv7()"),
                Case.violates("pricing.payment_charges.payment_charges_no_truncate", "the charges truncated")
                        .truncate("pricing.payment_charges")
                        .state("23001")
                        .saying("pricing.payment_charges is never truncated"),
                Case.violates("pricing.payment_charge_lines.payment_charge_lines_amounts", "more than the rate gave")
                        .update("pricing.payment_charge_lines", FEE_LINE, "amount = calculated_amount + 1"),
                Case.violates("pricing.payment_charge_lines.payment_charge_lines_amounts", "a negative calculation")
                        .update("pricing.payment_charge_lines", FEE_LINE, "calculated_amount = -1, amount = 0"),
                Case.violates("pricing.payment_charge_lines.payment_charge_lines_base_range", "a negative base")
                        .update("pricing.payment_charge_lines", FEE_LINE, "base = -1"),
                Case.violates("pricing.payment_charge_lines.payment_charge_lines_base_range", "a base of 10^15")
                        .update("pricing.payment_charge_lines", FEE_LINE, "base = 1000000000000000"),
                Case.violates("pricing.payment_charge_lines.payment_charge_lines_concept_known", "an unknown concept")
                        .update("pricing.payment_charge_lines", FEE_LINE, "concept = 'stamp'"),
                Case.violates("pricing.payment_charge_lines.payment_charge_lines_number_in_range", "line 4 of 3")
                        .update("pricing.payment_charge_lines", FEE_LINE, "line_no = 4"),
                Case.violates("pricing.payment_charge_lines.payment_charge_lines_number_in_range", "line 0")
                        .update("pricing.payment_charge_lines", FEE_LINE, "line_no = 0"),
                Case.violates("pricing.payment_charge_lines.payment_charge_lines_rate_range", "a rate above 100 %")
                        .update("pricing.payment_charge_lines", FEE_LINE, "rate = 100001"),
                Case.violates("pricing.payment_charge_lines.payment_charge_lines_rate_range", "a negative rate")
                        .update("pricing.payment_charge_lines", FEE_LINE, "rate = -1"),
                Case.violates("pricing.payment_charge_lines.payment_charge_lines_version", "a fee with no tariff")
                        .update("pricing.payment_charge_lines", FEE_LINE, "fee_tariff_id = NULL"),
                Case.violates("pricing.payment_charge_lines.payment_charge_lines_version", "a VAT naming a tariff")
                        .update("pricing.payment_charge_lines", VAT_LINE, "fee_tariff_id = uuidv7()"),
                Case.violates("pricing.payment_charge_lines.payment_charge_lines_version", "a withholding of no rule")
                        .update("pricing.payment_charge_lines", WITHHOLDING_LINE, "withholding_rule_id = NULL"),
                Case.violates("pricing.payment_charge_lines.payment_charge_lines_version", "a fee naming a version")
                        .update("pricing.payment_charge_lines", FEE_LINE, "withholding_version_id = uuidv7()"),
                Case.violates("pricing.payment_charge_lines.payment_charge_lines_version", "a VAT naming a rule")
                        .update("pricing.payment_charge_lines", VAT_LINE, "withholding_rule_id = ${withholdingRule}"),
                Case.violates("pricing.payment_charge_lines.payment_charge_lines_payment_fk", "a payment of 4 charges")
                        .update("pricing.payment_charge_lines", FEE_LINE, "charge_count = 4"),
                Case.violates("pricing.payment_charge_lines.payment_charge_lines_fee_fk", "an unknown tariff")
                        .update("pricing.payment_charge_lines", FEE_LINE, "fee_tariff_id = uuidv7()"),
                Case.violates("pricing.payment_charge_lines.payment_charge_lines_vat_fk", "an unknown VAT rate")
                        .update("pricing.payment_charge_lines", VAT_LINE, "vat_rate_id = uuidv7()"),
                Case.violates("pricing.payment_charge_lines.payment_charge_lines_withholding_fk", "a rule not its own")
                        .update("pricing.payment_charge_lines", WITHHOLDING_LINE, "withholding_rule_id = uuidv7()"),
                Case.violates("pricing.payment_charge_lines.payment_charge_lines_keep", "a charge changed")
                        .update("pricing.payment_charge_lines", FEE_LINE, "amount = amount - 1")
                        .state("23001"),
                Case.violates("pricing.payment_charge_lines.payment_charge_lines_keep", "a charge deleted")
                        .delete("pricing.payment_charge_lines", FEE_LINE)
                        .state("23001"),
                Case.violates("pricing.payment_charge_lines.payment_charge_lines_no_truncate", "the lines truncated")
                        .truncate("pricing.payment_charge_lines")
                        .state("23001")
                        .saying("pricing.payment_charge_lines is never truncated"));
    }
}
