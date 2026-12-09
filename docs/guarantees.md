# The database's guarantees

[Español](es/guarantees.md)

The rules that the database enforces by itself, whatever a service does, for whoever wants to know what it refuses. Written by `make guarantees-doc` from the catalogue of the migrated test database; do not edit it by hand. Every guarantee below is broken on purpose by at least one case of `make test-guarantees`, which checks that the refusal came from that guarantee (ADR 128). The Cases columns count the cases that break a guarantee and the cases that show the database accepts a value on its edge.

Besides these, every table is tried by table: each required column left empty, its primary key repeated and each foreign key of one column pointing nowhere. ADR 134 lists rules that stay in the services, and why.

| Schema | Tables | Guarantees | Cases |
| --- | --- | --- | --- |
| accounts | 5 | 50 | 75 |
| bank | 9 | 47 | 78 |
| common | 11 | 51 | 89 |
| identity | 8 | 45 | 76 |
| ledger | 11 | 98 | 178 |
| payments | 6 | 84 | 146 |
| payouts | 8 | 95 | 154 |
| pricing | 8 | 77 | 130 |
| rail | 15 | 77 | 138 |
| receiver | 2 | 7 | 18 |
| reconciliation | 11 | 90 | 172 |
| webhooks | 3 | 24 | 49 |

## accounts

### accounts.accounts

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `accounts_balance_constraint_known` | check | `CHECK ((balance_constraint = ANY (ARRAY['none'::text, 'non_negative'::text])))` | 1 |
| `accounts_balance_constraint_on_posting_only` | check | `CHECK (((kind = 'posting'::text) OR (balance_constraint = 'none'::text)))` | 1 |
| `accounts_closed_at_matches_status` | check | `CHECK (((status = 'closed'::text) = (closed_at IS NOT NULL)))` | 2 |
| `accounts_code_format` | check | `CHECK (((char_length(code) <= 64) AND (code ~ '^[1-9][0-9]{3}(\.[0-9A-Z]{1,12})*$'::text)))` | 3 |
| `accounts_code_unique` | unique | `UNIQUE (organization_id, code)` | 1 |
| `accounts_currency_on_posting_only` | check | `CHECK (((kind = 'posting'::text) = (currency IS NOT NULL)))` | 2 |
| `accounts_four_digit_codes_are_system` | check | `CHECK (((origin = 'system'::text) = (code ~ '^[1-9][0-9]{3}$'::text)))` | 1 |
| `accounts_kind_known` | check | `CHECK ((kind = ANY (ARRAY['group'::text, 'posting'::text])))` | 1 |
| `accounts_name_length` | check | `CHECK ((((char_length(name) >= 1) AND (char_length(name) <= 120)) AND (name = btrim(name))))` | 3 |
| `accounts_origin_known` | check | `CHECK ((origin = ANY (ARRAY['system'::text, 'custom'::text, 'wallet'::text])))` | 1 |
| `accounts_parent_fk` | foreign-key | `FOREIGN KEY (organization_id, parent_id, type, fits) REFERENCES accounts.accounts(organization_id, id, type, accepts)` | 3 |
| `accounts_parent_key` | unique | `UNIQUE (organization_id, id, type, accepts)` | 1 |
| `accounts_purpose_format` | check | `CHECK ((purpose ~ '^[a-z]+(_[a-z]+)*$'::text))` | 1 |
| `accounts_purpose_on_system_only` | check | `CHECK (((origin = 'system'::text) = (purpose IS NOT NULL)))` | 1 |
| `accounts_roots_are_system` | check | `CHECK (((parent_id IS NOT NULL) OR (origin = 'system'::text)))` | 1 |
| `accounts_status_known` | check | `CHECK ((status = ANY (ARRAY['active'::text, 'closed'::text])))` | 1 |
| `accounts_system_always_active` | check | `CHECK (((origin <> 'system'::text) OR (status = 'active'::text)))` | 1 |
| `accounts_type_known` | check | `CHECK ((type = ANY (ARRAY['asset'::text, 'liability'::text, 'equity'::text, 'income'::text, 'expense'::text])))` | 1 |
| `accounts_wallet_key` | unique | `UNIQUE (organization_id, id, currency, origin)` | 1 |
| `accounts_wallet_shape` | check | `CHECK (((origin <> 'wallet'::text) OR ((kind = 'posting'::text) AND (type = 'liability'::text) AND (balance_constraint = 'non_negative'::text))))` | 2 |
| `accounts_purpose_key` | partial-unique-index | `CREATE UNIQUE INDEX accounts_purpose_key ON accounts.accounts USING btree (organization_id, purpose, currency) NULLS NOT DISTINCT WHERE (purpose IS NOT NULL)` | 2 |
| `accounts_keep` | trigger | `after delete or update, runs accounts.refuse_changes()` | 3 |
| `accounts_no_truncate` | trigger | `before truncate, runs accounts.refuse_truncate()` | 1 |
| `accounts_wallet_has_its_wallet` | trigger | `after insert, runs accounts.check_wallet_account()` | 2 |

### accounts.charts

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `charts_catalogue_version_not_negative` | check | `CHECK ((catalogue_version >= 0))` | 1 |
| `charts_last_wallet_number_not_negative` | check | `CHECK ((last_wallet_number >= 0))` | 1 |
| `charts_keep` | trigger | `after delete or update, runs accounts.refuse_changes()` | 2 |
| `charts_no_truncate` | trigger | `before truncate, runs accounts.refuse_truncate()` | 1 |

### accounts.currencies

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `currencies_code_iso4217` | check | `CHECK ((code ~ '^[A-Z]{3}$'::text))` | 1 |
| `currencies_minor_units_range` | check | `CHECK (((minor_units >= 0) AND (minor_units <= 4)))` | 3 |

### accounts.holders

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `holders_document_complete` | check | `CHECK (((document_type IS NULL) = (document_number IS NULL)))` | 1 |
| `holders_document_number_format` | check | `CHECK ( CASE document_type WHEN 'cc'::text THEN (document_number ~ '^[1-9][0-9]{2,9}$'::text) WHEN 'ce'::text THEN (document_number ~ '^[1-9][0-9]{2,9}$'::text) WHEN 'nit'::text THEN (document_number ~ '^[0-9]{5,15}-[0-9]$'::text) WHEN 'pp'::text THEN (document_number ~ '^[A-Z0-9]{5,20}$'::text) ELSE true END)` | 3 |
| `holders_document_type_known` | check | `CHECK ((document_type = ANY (ARRAY['cc'::text, 'ce'::text, 'nit'::text, 'pp'::text])))` | 1 |
| `holders_kind_known` | check | `CHECK ((kind = ANY (ARRAY['customer'::text, 'merchant'::text])))` | 1 |
| `holders_name_length` | check | `CHECK ((((char_length(name) >= 1) AND (char_length(name) <= 120)) AND (name = btrim(name))))` | 3 |
| `holders_reference_length` | check | `CHECK ((((char_length(external_reference) >= 1) AND (char_length(external_reference) <= 64)) AND (external_reference = btrim(external_reference))))` | 3 |
| `holders_reference_unique` | unique | `UNIQUE (organization_id, external_reference)` | 1 |
| `holders_wallet_key` | unique | `UNIQUE (organization_id, id)` | 1 |
| `holders_document_unique` | partial-unique-index | `CREATE UNIQUE INDEX holders_document_unique ON accounts.holders USING btree (organization_id, document_type, document_number) WHERE (document_type IS NOT NULL)` | 1 |
| `holders_document_once` | trigger | `after update, runs accounts.give_document_once()` | 2 |
| `holders_keep` | trigger | `after delete or update, runs accounts.refuse_changes()` | 1 |
| `holders_no_truncate` | trigger | `before truncate, runs accounts.refuse_truncate()` | 1 |

### accounts.wallets

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `wallets_account_fk` | foreign-key | `FOREIGN KEY (organization_id, account_id, currency, account_origin) REFERENCES accounts.accounts(organization_id, id, currency, origin)` | 2 |
| `wallets_account_unique` | unique | `UNIQUE (account_id)` | 1 |
| `wallets_holder_fk` | foreign-key | `FOREIGN KEY (organization_id, holder_id) REFERENCES accounts.holders(organization_id, id)` | 1 |
| `wallets_one_per_holder_and_currency` | unique | `UNIQUE (holder_id, currency)` | 1 |
| `wallets_organization_key` | unique | `UNIQUE (organization_id, id)` | 1 |
| `wallets_in_their_holder_group` | trigger | `after insert, runs accounts.check_wallet_group()` | 2 |
| `wallets_keep` | trigger | `after delete or update, runs accounts.refuse_changes()` | 1 |
| `wallets_no_truncate` | trigger | `before truncate, runs accounts.refuse_truncate()` | 1 |

## bank

### bank.accounts

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `accounts_balance_never_negative` | check | `CHECK (((balance >= 0) AND (balance <= '9007199254740991'::bigint)))` | 3 |
| `accounts_currency` | check | `CHECK ((currency = 'COP'::text))` | 1 |
| `accounts_number_format` | check | `CHECK ((account_number ~ '^[0-9]{10}$'::text))` | 1 |
| `accounts_number_unique` | unique | `UNIQUE (account_number)` | 1 |
| `accounts_sequence` | check | `CHECK ((last_sequence >= 0))` | 1 |
| `accounts_keep` | trigger | `after delete or update, runs bank.refuse_changes()` | 3 |

### bank.batches

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `batches_counts` | check | `CHECK (((transaction_count >= 1) AND (control_sum >= 1)))` | 1 |
| `batches_file_unique` | unique | `UNIQUE (file_id)` | 1 |
| `batches_message_unique` | unique | `UNIQUE (participant_id, message_id)` | 1 |
| `batches_processed` | check | `CHECK ((((status = 'processed'::text) = (processed_on IS NOT NULL)) AND ((status = 'processed'::text) = (processed_at IS NOT NULL)) AND ((processed_on IS NULL) OR (processed_on >= business_date))))` | 4 |
| `batches_status_known` | check | `CHECK ((status = ANY (ARRAY['received'::text, 'processed'::text])))` | 1 |
| `batches_keep` | trigger | `after delete or update, runs bank.refuse_changes()` | 3 |

### bank.calendar

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `calendar_one_row` | check | `CHECK (id)` | 1 |
| `calendar_weekday` | check | `CHECK (((EXTRACT(isodow FROM business_date) >= (1)::numeric) AND (EXTRACT(isodow FROM business_date) <= (5)::numeric)))` | 3 |

### bank.day_closes

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `day_closes_counts` | check | `CHECK (((batches >= 0) AND (paid >= 0) AND (rejected >= 0) AND (returned >= 0) AND (published >= 0)))` | 1 |
| `day_closes_in_order` | check | `CHECK ((next_date > business_date))` | 1 |
| `day_closes_keep` | trigger | `after delete or update, runs bank.refuse_changes()` | 2 |

### bank.deposits

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `deposits_amount_range` | check | `CHECK (((amount >= 1) AND (amount <= '999999999999999'::bigint)))` | 2 |
| `deposits_reference_length` | check | `CHECK ((((char_length(reference) >= 1) AND (char_length(reference) <= 64)) AND (reference = btrim(reference))))` | 4 |
| `deposits_reference_unique` | unique | `UNIQUE (participant_id, reference)` | 1 |
| `deposits_keep` | trigger | `after delete or update, runs bank.refuse_changes()` | 2 |

### bank.destination_banks

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `destination_banks_code_format` | check | `CHECK ((code ~ '^[0-9]{4}$'::text))` | 1 |

### bank.faults

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `faults_kind_known` | check | `CHECK ((kind = ANY (ARRAY['late_report'::text, 'duplicate_report'::text, 'lost_report'::text, 'return_paid'::text])))` | 1 |
| `faults_mode_known` | check | `CHECK ((mode = ANY (ARRAY['off'::text, 'next'::text, 'on'::text])))` | 1 |

### bank.files

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `files_direction_known` | check | `CHECK ((direction = ANY (ARRAY['received'::text, 'published'::text])))` | 1 |
| `files_fingerprint` | check | `CHECK ((sha256 = sha256(content)))` | 1 |
| `files_publication` | check | `CHECK (((sequence IS NULL) = (published_at IS NULL)))` | 1 |
| `files_received_shape` | check | `CHECK (((direction = 'published'::text) OR ((sequence IS NULL) AND (published_at IS NULL) AND (publish_on IS NULL) AND (NOT withheld))))` | 2 |
| `files_sequence_positive` | check | `CHECK ((sequence >= 1))` | 1 |
| `files_type_direction` | check | `CHECK (((direction = 'received'::text) = (file_type = 'pain.001.001.09'::text)))` | 1 |
| `files_type_known` | check | `CHECK ((file_type = ANY (ARRAY['pain.001.001.09'::text, 'pain.002.001.10'::text, 'camt.054.001.08'::text])))` | 1 |
| `files_outbox` | partial-unique-index | `CREATE UNIQUE INDEX files_outbox ON bank.files USING btree (participant_id, sequence) WHERE (sequence IS NOT NULL)` | 1 |
| `files_received_once` | partial-unique-index | `CREATE UNIQUE INDEX files_received_once ON bank.files USING btree (participant_id, message_id) WHERE (direction = 'received'::text)` | 2 |
| `files_keep` | trigger | `after delete or update, runs bank.refuse_changes()` | 3 |

### bank.transactions

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `transactions_amount_range` | check | `CHECK (((amount >= 1) AND (amount <= '999999999999999'::bigint)))` | 2 |
| `transactions_currency` | check | `CHECK ((currency = 'COP'::text))` | 1 |
| `transactions_decided` | check | `CHECK (((status = 'pending'::text) = (decided_on IS NULL)))` | 1 |
| `transactions_end_to_end_unique` | unique | `UNIQUE (batch_id, end_to_end_id)` | 1 |
| `transactions_position_unique` | unique | `UNIQUE (batch_id, "position")` | 1 |
| `transactions_reason_known` | check | `CHECK ((reason = ANY (ARRAY['AC01'::text, 'AC04'::text, 'AC06'::text, 'AM04'::text, 'RC01'::text, 'MS03'::text])))` | 1 |
| `transactions_rejected` | check | `CHECK (((status = 'rejected'::text) = (reason IS NOT NULL)))` | 2 |
| `transactions_return_due` | check | `CHECK ((((return_due_on IS NULL) = (return_reason IS NULL)) AND ((return_due_on IS NULL) OR (status = ANY (ARRAY['paid'::text, 'returned'::text]))) AND (return_due_on > decided_on)))` | 3 |
| `transactions_return_reason_known` | check | `CHECK ((return_reason = ANY (ARRAY['AC04'::text, 'MS03'::text])))` | 1 |
| `transactions_returned` | check | `CHECK ((((status = 'returned'::text) = (returned_on IS NOT NULL)) AND ((status <> 'returned'::text) OR (return_due_on IS NOT NULL))))` | 2 |
| `transactions_status_known` | check | `CHECK ((status = ANY (ARRAY['pending'::text, 'paid'::text, 'rejected'::text, 'returned'::text])))` | 1 |
| `transactions_decided_once` | trigger | `after insert or update, runs bank.decide_transaction_once()` | 5 |
| `transactions_keep` | trigger | `after delete or update, runs bank.refuse_changes()` | 2 |

## common

### common.consumer_lag

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `consumer_lag_offsets` | check | `CHECK (((committed_offset >= 0) AND (end_offset >= 0)))` | 2 |

### common.event_coverage

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `event_coverage_topic_format` | check | `CHECK ((topic ~ '^[a-z]+(\.[a-z]+(-[a-z]+)*)+\.v[1-9][0-9]*$'::text))` | 2 |
| `event_coverage_insert_only` | trigger | `before delete or update, runs common.refuse_change()` | 2 |
| `event_coverage_no_truncate` | trigger | `before truncate, runs common.refuse_truncate()` | 1 |

### common.idempotency_keys

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `idempotency_keys_expire_after_creation` | check | `CHECK ((expires_at > created_at))` | 1 |
| `idempotency_keys_fingerprint_sha256` | check | `CHECK ((octet_length(fingerprint) = 32))` | 1 |
| `idempotency_keys_key_format` | check | `CHECK ((idempotency_key ~ '^[A-Za-z0-9._:-]{8,128}$'::text))` | 2 |
| `idempotency_keys_only_successes` | check | `CHECK (((status_code >= 200) AND (status_code <= 299)))` | 2 |
| `idempotency_keys_scope_kind_known` | check | `CHECK ((scope_kind = ANY (ARRAY['organization'::text, 'user'::text])))` | 1 |
| `idempotency_keys_completed` | trigger | `after insert or update, runs common.check_key_completed()` | 3 |

### common.inbox

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `inbox_consumer_format` | check | `CHECK ((consumer ~ '^[a-z]+(-[a-z]+)*$'::text))` | 2 |

### common.invariant_evaluations

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `invariant_evaluations_last` | check | `CHECK ((((started_at IS NULL) = (finished_at IS NULL)) AND ((started_at IS NULL) = (trigger IS NULL)) AND (finished_at >= started_at)))` | 3 |
| `invariant_evaluations_position` | check | `CHECK ((activity_position >= 0))` | 1 |
| `invariant_evaluations_running` | check | `CHECK (((running_since IS NULL) = (running_trigger IS NULL)))` | 1 |
| `invariant_evaluations_trigger_known` | check | `CHECK (((trigger = ANY (ARRAY['job'::text, 'request'::text, 'command'::text])) AND (running_trigger = ANY (ARRAY['job'::text, 'request'::text, 'command'::text]))))` | 2 |

### common.invariant_failures

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `invariant_failures_evaluations` | check | `CHECK ((evaluations >= 1))` | 1 |
| `invariant_failures_examples` | check | `CHECK (((jsonb_typeof(examples) = 'array'::text) AND (jsonb_array_length(examples) <= 20)))` | 1 |
| `invariant_failures_figures` | check | `CHECK (((jsonb_typeof(first_figures) = 'object'::text) AND (jsonb_typeof(last_figures) = 'object'::text)))` | 1 |
| `invariant_failures_in_order` | check | `CHECK (((last_seen_at >= failing_since) AND (recovered_at >= last_seen_at)))` | 2 |
| `invariant_failures_invariant_format` | check | `CHECK ((invariant ~ '^[a-z]+(-[a-z]+)*$'::text))` | 1 |
| `invariant_failures_since_is_id_time` | check | `CHECK ((NOT (failing_since IS DISTINCT FROM uuid_extract_timestamp(id))))` | 2 |
| `invariant_failures_one_open` | partial-unique-index | `CREATE UNIQUE INDEX invariant_failures_one_open ON common.invariant_failures USING btree (organization_id, invariant) WHERE (recovered_at IS NULL)` | 2 |
| `invariant_failures_kept` | trigger | `after delete or update, runs common.keep_invariant_failure()` | 6 |
| `invariant_failures_no_truncate` | trigger | `before truncate, runs common.refuse_truncate()` | 1 |

### common.invariant_results

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `invariant_results_examples` | check | `CHECK (((jsonb_typeof(examples) = 'array'::text) AND (jsonb_array_length(examples) <= 20) AND ((status = 'fails'::text) OR (jsonb_array_length(examples) = 0))))` | 2 |
| `invariant_results_figures` | check | `CHECK ((jsonb_typeof(figures) = 'object'::text))` | 1 |
| `invariant_results_invariant_format` | check | `CHECK ((invariant ~ '^[a-z]+(-[a-z]+)*$'::text))` | 1 |
| `invariant_results_note_format` | check | `CHECK ((note ~ '^[a-z]+(_[a-z]+)*(,[a-z]+(_[a-z]+)*)*$'::text))` | 1 |
| `invariant_results_reason` | check | `CHECK (((status = 'not_evaluable'::text) = (reason IS NOT NULL)))` | 2 |
| `invariant_results_reason_format` | check | `CHECK ((reason ~ '^[a-z]+(_[a-z]+)*(,[a-z]+(_[a-z]+)*)*$'::text))` | 1 |
| `invariant_results_status_known` | check | `CHECK ((status = ANY (ARRAY['holds'::text, 'fails'::text, 'not_evaluable'::text])))` | 1 |
| `invariant_results_trigger_known` | check | `CHECK ((trigger = ANY (ARRAY['job'::text, 'request'::text, 'command'::text])))` | 1 |

### common.job_status

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `job_status_details` | check | `CHECK ((jsonb_typeof(details) = 'object'::text))` | 1 |
| `job_status_failure` | check | `CHECK (((last_failed_at IS NULL) = (last_failure IS NULL)))` | 2 |
| `job_status_failure_format` | check | `CHECK ((last_failure ~ '^[A-Za-z0-9_$.]{1,200}$'::text))` | 1 |
| `job_status_name_format` | check | `CHECK ((job ~ '^[a-z]+(-[a-z]+)*$'::text))` | 1 |
| `job_status_pending` | check | `CHECK (((pending >= 0) AND ((pending > 0) OR (oldest_pending_at IS NULL))))` | 2 |

### common.outbox

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `outbox_event_id_is_v7` | check | `CHECK ((NOT (uuid_extract_version(event_id) IS DISTINCT FROM 7)))` | 2 |
| `outbox_event_unique` | unique | `UNIQUE (event_id)` | 1 |
| `outbox_message_is_an_object` | check | `CHECK (("left"(message, 1) = '{'::text))` | 1 |
| `outbox_published_after` | check | `CHECK ((published_at >= (occurred_at - '00:01:00'::interval)))` | 1 |
| `outbox_schema_version_range` | check | `CHECK (((schema_version >= 1) AND (schema_version <= 999)))` | 3 |
| `outbox_topic_format` | check | `CHECK ((topic ~ '^[a-z]+(\.[a-z]+(-[a-z]+)*)+\.v[1-9][0-9]*$'::text))` | 2 |
| `outbox_traceparent_format` | check | `CHECK ((traceparent ~ '^[0-9a-f]{2}-[0-9a-f]{32}-[0-9a-f]{16}-[0-9a-f]{2}$'::text))` | 1 |
| `outbox_type_format` | check | `CHECK ((event_type ~ '^[a-z]+(_[a-z]+)*\.[a-z]+(_[a-z]+)*$'::text))` | 1 |
| `outbox_insert_only` | trigger | `after delete or update, runs common.keep_outbox()` | 4 |
| `outbox_no_truncate` | trigger | `before truncate, runs common.refuse_truncate()` | 1 |

### common.outbox_lanes

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `outbox_lanes_range` | check | `CHECK (((lane >= 0) AND (lane <= 7)))` | 3 |
| `outbox_lanes_stopped` | check | `CHECK ((((stopped_at IS NULL) = (stopped_by_event IS NULL)) AND ((stopped_at IS NULL) = (stopped_reason IS NULL))))` | 3 |
| `outbox_lanes_stopped_reason_length` | check | `CHECK (((char_length(stopped_reason) >= 1) AND (char_length(stopped_reason) <= 500)))` | 3 |

### common.outbox_sent

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `outbox_sent_range` | check | `CHECK (((lane >= 0) AND (lane <= 7)))` | 3 |

## identity

### identity.api_tokens

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `api_tokens_expire_after_creation` | check | `CHECK ((expires_at > created_at))` | 1 |
| `api_tokens_id_is_v8` | check | `CHECK ((NOT (uuid_extract_version(id) IS DISTINCT FROM 8)))` | 2 |
| `api_tokens_name_length` | check | `CHECK ((((char_length(name) >= 1) AND (char_length(name) <= 80)) AND (name = btrim(name))))` | 4 |
| `api_tokens_prefix_format` | check | `CHECK ((secret_prefix ~ '^plt_[A-Za-z0-9_-]{8}$'::text))` | 1 |
| `api_tokens_revocation_complete` | check | `CHECK (((revoked_at IS NULL) = (revoked_by IS NULL)))` | 1 |
| `api_tokens_revoked_after_creation` | check | `CHECK ((revoked_at >= created_at))` | 1 |
| `api_tokens_scopes_format` | check | `CHECK (((array_position(scopes, NULL::text) IS NULL) AND (array_to_string(scopes, ' '::text) ~ '^[a-z]+(\.[a-z]+)+( [a-z]+(\.[a-z]+)+)*$'::text)))` | 2 |
| `api_tokens_scopes_present` | check | `CHECK (((cardinality(scopes) >= 1) AND (cardinality(scopes) <= 64)))` | 2 |
| `api_tokens_secret_hash_sha256` | check | `CHECK ((octet_length(secret_hash) = 32))` | 1 |
| `api_tokens_used_after_creation` | check | `CHECK ((last_used_at >= created_at))` | 1 |
| `api_tokens_live_name_key` | partial-unique-index | `CREATE UNIQUE INDEX api_tokens_live_name_key ON identity.api_tokens USING btree (organization_id, name) WHERE (revoked_at IS NULL)` | 2 |
| `api_tokens_secret_hash_key` | unique-index | `CREATE UNIQUE INDEX api_tokens_secret_hash_key ON identity.api_tokens USING btree (secret_hash)` | 1 |
| `api_tokens_keep` | trigger | `after delete or update, runs identity.keep_api_token()` | 4 |
| `api_tokens_no_truncate` | trigger | `before truncate, runs identity.refuse_truncate()` | 1 |

### identity.attempts

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `attempts_counted` | check | `CHECK ((attempts >= 1))` | 2 |
| `attempts_key_hash_sha256` | check | `CHECK ((octet_length(key_hash) = 32))` | 1 |
| `attempts_kind_known` | check | `CHECK ((kind = ANY (ARRAY['sign-in-account'::text, 'sign-in-origin'::text, 'registration-origin'::text])))` | 1 |

### identity.invitations

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `invitations_accepted_together` | check | `CHECK (((accepted_by IS NULL) = (accepted_at IS NULL)))` | 1 |
| `invitations_email_length` | check | `CHECK (((char_length(email) >= 3) AND (char_length(email) <= 254)))` | 2 |
| `invitations_email_normalized` | check | `CHECK ((email = lower(btrim(email))))` | 2 |
| `invitations_ends_once` | check | `CHECK (((accepted_at IS NULL) OR (cancelled_at IS NULL)))` | 1 |
| `invitations_role_known` | check | `CHECK ((role = ANY (ARRAY['owner'::text, 'admin'::text, 'operator'::text, 'viewer'::text])))` | 1 |
| `invitations_one_open` | partial-unique-index | `CREATE UNIQUE INDEX invitations_one_open ON identity.invitations USING btree (organization_id, email) WHERE ((accepted_at IS NULL) AND (cancelled_at IS NULL))` | 2 |

### identity.memberships

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `memberships_member_once` | unique | `UNIQUE (organization_id, user_id)` | 1 |
| `memberships_role_known` | check | `CHECK ((role = ANY (ARRAY['owner'::text, 'admin'::text, 'operator'::text, 'viewer'::text])))` | 1 |
| `memberships_keep_an_owner` | trigger | `after delete or update of role, organization_id, runs identity.check_organization_has_owner()` | 3 |

### identity.organizations

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `organizations_name_length` | check | `CHECK (((char_length(name) >= 1) AND (char_length(name) <= 120)))` | 3 |
| `organizations_name_trimmed` | check | `CHECK ((name = btrim(name)))` | 1 |
| `organizations_have_an_owner` | trigger | `after insert, runs identity.check_organization_has_owner()` | 2 |

### identity.security_events

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `security_events_id_is_v7` | check | `CHECK ((NOT (uuid_extract_version(id) IS DISTINCT FROM 7)))` | 1 |
| `security_events_kind_known` | check | `CHECK ((kind = ANY (ARRAY['signed_in'::text, 'sign_in_failed'::text, 'sign_in_wait_imposed'::text, 'registration_wait_imposed'::text, 'signed_out'::text, 'password_changed'::text, 'password_change_failed'::text, 'token_created'::text, 'token_revoked'::text, 'member_invited'::text, 'invitation_cancelled'::text, 'invitation_accepted'::text, 'role_changed'::text, 'member_removed'::text, 'adjustment_approved'::text, 'adjustment_rejected'::text])))` | 1 |
| `security_events_organization_kinds` | check | `CHECK (((kind <> ALL (ARRAY['token_created'::text, 'token_revoked'::text, 'member_invited'::text, 'invitation_cancelled'::text, 'invitation_accepted'::text, 'role_changed'::text, 'member_removed'::text, 'adjustment_approved'::text, 'adjustment_rejected'::text])) OR ((organization_id IS NOT NULL) AND (actor_id IS NOT NULL) AND ((subject_id IS NOT NULL) OR (user_id IS NOT NULL)))))` | 3 |
| `security_events_person_kinds` | check | `CHECK (((kind <> ALL (ARRAY['signed_in'::text, 'signed_out'::text, 'password_changed'::text, 'password_change_failed'::text])) OR ((user_id IS NOT NULL) AND (NOT (actor_id IS DISTINCT FROM user_id)))))` | 2 |
| `security_events_previous_role_known` | check | `CHECK ((previous_role = ANY (ARRAY['owner'::text, 'admin'::text, 'operator'::text, 'viewer'::text])))` | 1 |
| `security_events_role_known` | check | `CHECK ((role = ANY (ARRAY['owner'::text, 'admin'::text, 'operator'::text, 'viewer'::text])))` | 1 |
| `security_events_wait_on_waits` | check | `CHECK ( CASE WHEN (kind = ANY (ARRAY['sign_in_wait_imposed'::text, 'registration_wait_imposed'::text])) THEN COALESCE((wait_seconds > 0), false) ELSE (wait_seconds IS NULL) END)` | 4 |
| `security_events_insert_only` | trigger | `before delete or update, runs identity.refuse_change()` | 2 |
| `security_events_no_truncate` | trigger | `before truncate, runs identity.refuse_truncate()` | 1 |

### identity.sessions

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `sessions_expire_after_creation` | check | `CHECK ((expires_at > created_at))` | 1 |
| `sessions_token_hash_sha256` | check | `CHECK ((octet_length(token_hash) = 32))` | 1 |
| `sessions_token_hash_key` | unique-index | `CREATE UNIQUE INDEX sessions_token_hash_key ON identity.sessions USING btree (token_hash)` | 1 |

### identity.users

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `users_display_name_length` | check | `CHECK (((char_length(display_name) >= 1) AND (char_length(display_name) <= 120)))` | 3 |
| `users_email_length` | check | `CHECK (((char_length(email) >= 3) AND (char_length(email) <= 254)))` | 3 |
| `users_email_normalized` | check | `CHECK ((email = lower(btrim(email))))` | 2 |
| `users_email_key` | unique-index | `CREATE UNIQUE INDEX users_email_key ON identity.users USING btree (email)` | 1 |

## ledger

### ledger.balance_deltas

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `balance_deltas_amount_range` | check | `CHECK (((amount >= 1) AND (amount <= '999999999999999'::bigint)))` | 3 |
| `balance_deltas_line_fk` | foreign-key | `FOREIGN KEY (entry_id, line_no) REFERENCES entry_lines(entry_id, line_no)` | 1 |
| `balance_deltas_side_known` | check | `CHECK ((side = ANY (ARRAY['debit'::text, 'credit'::text])))` | 1 |
| `balance_deltas_insert_only` | trigger | `before update, runs ledger.refuse_change()` | 2 |
| `balance_deltas_no_truncate` | trigger | `before truncate, runs ledger.refuse_truncate()` | 1 |
| `balance_deltas_turnover_limit` | trigger | `before insert, runs ledger.check_delta_turnover()` | 3 |

### ledger.balances

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `balances_account_fk` | foreign-key | `FOREIGN KEY (organization_id, account_id, currency, account_origin) REFERENCES accounts.accounts(organization_id, id, currency, origin)` | 2 |
| `balances_available_non_negative` | check | `CHECK (((balance_constraint <> 'non_negative'::text) OR (( CASE normal_side WHEN 'debit'::text THEN (debits - credits) ELSE (credits - debits) END - held) >= 0)))` | 3 |
| `balances_constraint_known` | check | `CHECK ((balance_constraint = ANY (ARRAY['none'::text, 'non_negative'::text])))` | 1 |
| `balances_folding_stopped` | check | `CHECK (((folding_stopped_at IS NULL) OR (balance_constraint = 'none'::text)))` | 2 |
| `balances_held_range` | check | `CHECK (((held >= 0) AND (held <= '9007199254740991'::bigint)))` | 2 |
| `balances_held_where_constrained` | check | `CHECK (((balance_constraint = 'non_negative'::text) OR (held = 0)))` | 1 |
| `balances_hold_key` | unique | `UNIQUE (account_id, organization_id, currency, balance_constraint)` | 1 |
| `balances_line_key` | unique | `UNIQUE (account_id, organization_id, currency)` | 1 |
| `balances_normal_side_known` | check | `CHECK ((normal_side = ANY (ARRAY['debit'::text, 'credit'::text])))` | 1 |
| `balances_turnover_limit` | check | `CHECK ((((debits >= 0) AND (debits <= '9007199254740991'::bigint)) AND ((credits >= 0) AND (credits <= '9007199254740991'::bigint))))` | 3 |
| `balances_keep` | trigger | `after delete or update, runs ledger.keep_balance_identity()` | 3 |
| `balances_no_truncate` | trigger | `before truncate, runs ledger.refuse_truncate()` | 1 |

### ledger.entries

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `entries_description_length` | check | `CHECK ((((char_length(description) >= 1) AND (char_length(description) <= 200)) AND (description = btrim(description))))` | 4 |
| `entries_hold_capture_origin` | check | `CHECK (((kind = 'hold_capture'::text) = (NOT (origin_type IS DISTINCT FROM 'hold'::text))))` | 2 |
| `entries_incoming_payment_origin` | check | `CHECK (((kind = 'incoming_payment'::text) = (NOT (origin_type IS DISTINCT FROM 'incoming_payment'::text))))` | 2 |
| `entries_kind_known` | check | `CHECK ((kind = ANY (ARRAY['manual'::text, 'reversal'::text, 'hold_capture'::text, 'incoming_payment'::text, 'payment_return'::text, 'payout_request'::text, 'payout_cancellation'::text, 'payout_settlement'::text, 'payout_rejection'::text, 'payout_return'::text, 'reconciliation_adjustment'::text])))` | 1 |
| `entries_kind_origin_key` | unique | `UNIQUE (id, organization_id, kind, origin_id)` | 1 |
| `entries_line_count_range` | check | `CHECK (((line_count >= 2) AND (line_count <= 100)))` | 3 |
| `entries_line_key` | unique | `UNIQUE (organization_id, id, line_count)` | 1 |
| `entries_manual_without_origin` | check | `CHECK (((kind <> ALL (ARRAY['manual'::text, 'reversal'::text])) OR ((origin_type IS NULL) AND (origin_id IS NULL))))` | 3 |
| `entries_origin_complete` | check | `CHECK (((origin_type IS NULL) = (origin_id IS NULL)))` | 2 |
| `entries_origin_key` | unique | `UNIQUE (id, organization_id, origin_type, origin_id)` | 1 |
| `entries_origin_type_format` | check | `CHECK ((origin_type ~ '^[a-z]+(_[a-z]+)*$'::text))` | 1 |
| `entries_payment_return_origin` | check | `CHECK (((kind = 'payment_return'::text) = (NOT (origin_type IS DISTINCT FROM 'payment_return'::text))))` | 2 |
| `entries_payout_origin` | check | `CHECK (((kind = ANY (ARRAY['payout_request'::text, 'payout_cancellation'::text, 'payout_settlement'::text, 'payout_rejection'::text, 'payout_return'::text])) = (NOT (origin_type IS DISTINCT FROM 'payout'::text))))` | 2 |
| `entries_reconciliation_adjustment_origin` | check | `CHECK (((kind = 'reconciliation_adjustment'::text) = (NOT (origin_type IS DISTINCT FROM 'reconciliation_resolution'::text))))` | 1 |
| `entries_recorded_at_is_id_time` | check | `CHECK ((NOT (recorded_at IS DISTINCT FROM uuid_extract_timestamp(id))))` | 2 |
| `entries_reversal_link` | check | `CHECK (((kind = 'reversal'::text) = (reverses_entry_id IS NOT NULL)))` | 2 |
| `entries_one_per_payment` | partial-unique-index | `CREATE UNIQUE INDEX entries_one_per_payment ON ledger.entries USING btree (origin_type, origin_id) WHERE (kind = ANY (ARRAY['incoming_payment'::text, 'payment_return'::text]))` | 2 |
| `entries_one_per_payout_step` | partial-unique-index | `CREATE UNIQUE INDEX entries_one_per_payout_step ON ledger.entries USING btree (origin_id, kind) WHERE (kind = ANY (ARRAY['payout_request'::text, 'payout_cancellation'::text, 'payout_settlement'::text, 'payout_rejection'::text, 'payout_return'::text]))` | 2 |
| `entries_one_per_resolution` | partial-unique-index | `CREATE UNIQUE INDEX entries_one_per_resolution ON ledger.entries USING btree (origin_id) WHERE (kind = 'reconciliation_adjustment'::text)` | 1 |
| `entries_reversed_once` | partial-unique-index | `CREATE UNIQUE INDEX entries_reversed_once ON ledger.entries USING btree (reverses_entry_id) WHERE (reverses_entry_id IS NOT NULL)` | 1 |
| `entries_append_only` | trigger | `before delete or update, runs ledger.refuse_change()` | 2 |
| `entries_checked` | trigger | `after insert, runs ledger.check_entry()` | 7 |
| `entries_no_truncate` | trigger | `before truncate, runs ledger.refuse_truncate()` | 1 |

### ledger.entry_lines

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `entry_lines_account_fk` | foreign-key | `FOREIGN KEY (account_id, organization_id, currency) REFERENCES balances(account_id, organization_id, currency)` | 2 |
| `entry_lines_amount_range` | check | `CHECK (((amount >= 1) AND (amount <= '999999999999999'::bigint)))` | 3 |
| `entry_lines_entry_fk` | foreign-key | `FOREIGN KEY (organization_id, entry_id, line_count) REFERENCES entries(organization_id, id, line_count)` | 1 |
| `entry_lines_number_in_range` | check | `CHECK (((line_no >= 1) AND (line_no <= line_count)))` | 2 |
| `entry_lines_side_known` | check | `CHECK ((side = ANY (ARRAY['debit'::text, 'credit'::text])))` | 1 |
| `entry_lines_append_only` | trigger | `before delete or update, runs ledger.refuse_change()` | 2 |
| `entry_lines_no_truncate` | trigger | `before truncate, runs ledger.refuse_truncate()` | 1 |

### ledger.holds

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `holds_account_fk` | foreign-key | `FOREIGN KEY (account_id, organization_id, currency, balance_constraint) REFERENCES balances(account_id, organization_id, currency, balance_constraint)` | 2 |
| `holds_amount_range` | check | `CHECK (((amount >= 1) AND (amount <= '999999999999999'::bigint)))` | 3 |
| `holds_capture_complete` | check | `CHECK ((((status = 'captured'::text) = (captured_amount IS NOT NULL)) AND ((status = 'captured'::text) = (capture_entry_id IS NOT NULL))))` | 2 |
| `holds_captured_amount_range` | check | `CHECK (((captured_amount >= 1) AND (captured_amount <= amount)))` | 3 |
| `holds_created_at_is_id_time` | check | `CHECK ((NOT (created_at IS DISTINCT FROM uuid_extract_timestamp(id))))` | 2 |
| `holds_description_length` | check | `CHECK ((((char_length(description) >= 1) AND (char_length(description) <= 200)) AND (description = btrim(description))))` | 4 |
| `holds_expiry_range` | check | `CHECK (((expires_at >= (created_at + '00:01:00'::interval)) AND (expires_at <= (created_at + '720:00:00'::interval))))` | 3 |
| `holds_origin_complete` | check | `CHECK (((origin_type IS NULL) = (origin_id IS NULL)))` | 1 |
| `holds_origin_key` | unique | `UNIQUE (id, organization_id, origin_type, origin_id)` | 1 |
| `holds_origin_type_format` | check | `CHECK ((origin_type ~ '^[a-z]+(_[a-z]+)*$'::text))` | 1 |
| `holds_resolution_time` | check | `CHECK ((((status = 'active'::text) = (resolved_at IS NULL)) AND (resolved_at >= created_at)))` | 2 |
| `holds_resolved_in_time` | check | `CHECK ((((status <> 'captured'::text) OR (resolved_at < expires_at)) AND ((status <> 'expired'::text) OR (resolved_at >= expires_at))))` | 2 |
| `holds_resolver` | check | `CHECK (((status = ANY (ARRAY['captured'::text, 'released'::text])) = (resolved_by IS NOT NULL)))` | 2 |
| `holds_status_known` | check | `CHECK ((status = ANY (ARRAY['active'::text, 'captured'::text, 'released'::text, 'expired'::text])))` | 1 |
| `holds_capture_entry_unique` | partial-unique-index | `CREATE UNIQUE INDEX holds_capture_entry_unique ON ledger.holds USING btree (capture_entry_id) WHERE (capture_entry_id IS NOT NULL)` | 1 |
| `holds_no_truncate` | trigger | `before truncate, runs ledger.refuse_truncate()` | 1 |
| `holds_resolved_once` | trigger | `after insert or delete or update, runs ledger.resolve_hold_once()` | 8 |

### ledger.movements

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `movements_amount_range` | check | `CHECK (((amount >= 1) AND (amount <= '999999999999999'::bigint)))` | 3 |
| `movements_origin_complete` | check | `CHECK (((origin_type IS NULL) = (origin_id IS NULL)))` | 1 |
| `movements_side_known` | check | `CHECK ((side = ANY (ARRAY['debit'::text, 'credit'::text])))` | 1 |

### ledger.movements_projection

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `movements_projection_generation` | check | `CHECK ((generation >= 0))` | 1 |
| `movements_projection_one` | check | `CHECK ((name = 'movements'::text))` | 1 |
| `movements_projection_status_known` | check | `CHECK ((status = ANY (ARRAY['ready'::text, 'rebuilding'::text])))` | 1 |

### ledger.seal_chains

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `seal_chains_head` | check | `CHECK ((((last_number = 0) = (last_chain_sha256 IS NULL)) AND ((last_number = 0) = (last_sealed_at IS NULL))))` | 2 |
| `seal_chains_number` | check | `CHECK ((last_number >= 0))` | 1 |
| `seal_chains_sha256` | check | `CHECK ((octet_length(last_chain_sha256) = 32))` | 1 |
| `seal_chains_keep` | trigger | `after delete or update, runs ledger.keep_seal_chain()` | 3 |
| `seal_chains_no_truncate` | trigger | `before truncate, runs ledger.refuse_truncate()` | 1 |

### ledger.seal_totals

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `seal_totals_balanced` | check | `CHECK (((debits = credits) AND (debits > 0)))` | 2 |
| `seal_totals_currency` | check | `CHECK ((currency ~ '^[A-Z]{3}$'::text))` | 1 |
| `seal_totals_seal_fk` | foreign-key | `FOREIGN KEY (organization_id, seal_number) REFERENCES seals(organization_id, number)` | 1 |
| `seal_totals_insert_only` | trigger | `before delete or update, runs ledger.refuse_change()` | 2 |
| `seal_totals_no_truncate` | trigger | `before truncate, runs ledger.refuse_truncate()` | 1 |

### ledger.sealed_entries

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `sealed_entries_entry_fk` | foreign-key | `FOREIGN KEY (organization_id, entry_id, line_count) REFERENCES entries(organization_id, id, line_count)` | 1 |
| `sealed_entries_seal_fk` | foreign-key | `FOREIGN KEY (organization_id, seal_number) REFERENCES seals(organization_id, number)` | 1 |
| `sealed_entries_insert_only` | trigger | `before delete or update, runs ledger.refuse_change()` | 2 |
| `sealed_entries_no_truncate` | trigger | `before truncate, runs ledger.refuse_truncate()` | 1 |

### ledger.seals

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `seals_chain_key` | unique | `UNIQUE (organization_id, number, chain_sha256)` | 1 |
| `seals_chain_sha256` | check | `CHECK ((octet_length(chain_sha256) = 32))` | 1 |
| `seals_counts` | check | `CHECK ((((entry_count >= 1) AND (entry_count <= 5000)) AND (line_count >= (2 * entry_count))))` | 3 |
| `seals_entries_fingerprint` | check | `CHECK ((entries_sha256 = sha256(entry_digests)))` | 1 |
| `seals_entry_digests` | check | `CHECK ((octet_length(entry_digests) = (32 * entry_count)))` | 1 |
| `seals_entry_list` | check | `CHECK (((cardinality(entry_ids) = entry_count) AND (entry_ids[1] = first_entry_id) AND (entry_ids[entry_count] = last_entry_id) AND (first_entry_id <= last_entry_id)))` | 2 |
| `seals_follow_previous` | check | `CHECK ((((number = 1) AND (previous_number IS NULL) AND (previous_sha256 IS NULL)) OR ((number > 1) AND (previous_number IS NOT NULL) AND (previous_sha256 IS NOT NULL) AND (previous_number = (number - 1)) AND (octet_length(previous_sha256) = 32))))` | 4 |
| `seals_format_known` | check | `CHECK ((format_version = 1))` | 1 |
| `seals_number_range` | check | `CHECK ((number >= 1))` | 1 |
| `seals_previous_fk` | foreign-key | `FOREIGN KEY (organization_id, previous_number, previous_sha256) REFERENCES seals(organization_id, number, chain_sha256)` | 1 |
| `seals_checked` | trigger | `after insert, runs ledger.check_seal()` | 2 |
| `seals_insert_only` | trigger | `before delete or update, runs ledger.refuse_change()` | 2 |
| `seals_no_truncate` | trigger | `before truncate, runs ledger.refuse_truncate()` | 1 |

## payments

### payments.incoming_payments

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `incoming_payments_accepted_shape` | check | `CHECK (((status = ANY (ARRAY['received'::text, 'rejected'::text])) OR ((wallet_id IS NOT NULL) AND (account_id IS NOT NULL) AND (currency = 'COP'::text) AND (amount IS NOT NULL) AND ((amount >= 1) AND (amount <= '999999999999999'::bigint)))))` | 4 |
| `incoming_payments_available_where_credited` | check | `CHECK (((available_at IS NULL) OR ((status = ANY (ARRAY['completed'::text, 'returned'::text])) AND (available_at >= settled_at))))` | 2 |
| `incoming_payments_decided` | check | `CHECK (((status = 'received'::text) = (decided_at IS NULL)))` | 2 |
| `incoming_payments_entry` | check | `CHECK (((status = ANY (ARRAY['completed'::text, 'unapplied'::text, 'returned'::text])) = (entry_id IS NOT NULL)))` | 2 |
| `incoming_payments_entry_fk` | foreign-key | `FOREIGN KEY (entry_id, organization_id, entry_origin_type, id) REFERENCES entries(id, organization_id, origin_type, origin_id)` | 2 |
| `incoming_payments_failed` | check | `CHECK (((status = 'failed'::text) = (failed_at IS NOT NULL)))` | 2 |
| `incoming_payments_in_order` | check | `CHECK (((decided_at >= received_at) AND (settled_at >= decided_at) AND (failed_at >= decided_at) AND (returned_at >= settled_at)))` | 3 |
| `incoming_payments_rail_unique` | unique | `UNIQUE (organization_id, rail_transaction_id)` | 1 |
| `incoming_payments_reason_known` | check | `CHECK ((reason = ANY (ARRAY['AC03'::text, 'AC04'::text, 'AM02'::text, 'AM03'::text, 'AM05'::text, 'AB05'::text, 'AB06'::text, 'MS03'::text])))` | 1 |
| `incoming_payments_reason_where_refused` | check | `CHECK (((status = ANY (ARRAY['rejected'::text, 'failed'::text])) = (reason IS NOT NULL)))` | 2 |
| `incoming_payments_received_at_is_id_time` | check | `CHECK ((NOT (received_at IS DISTINCT FROM uuid_extract_timestamp(id))))` | 2 |
| `incoming_payments_release_hold_fk` | foreign-key | `FOREIGN KEY (release_hold_id, organization_id, release_hold_origin_type, id) REFERENCES holds(id, organization_id, origin_type, origin_id)` | 2 |
| `incoming_payments_release_hold_where_credited` | check | `CHECK (((release_hold_id IS NULL) OR ((status = ANY (ARRAY['completed'::text, 'returned'::text])) AND (available_at IS NOT NULL))))` | 2 |
| `incoming_payments_return_key` | unique | `UNIQUE (id, organization_id)` | 1 |
| `incoming_payments_returned` | check | `CHECK (((status = 'returned'::text) = (returned_at IS NOT NULL)))` | 2 |
| `incoming_payments_settled` | check | `CHECK (((status = ANY (ARRAY['completed'::text, 'unapplied'::text, 'returned'::text])) = (settled_at IS NOT NULL)))` | 2 |
| `incoming_payments_status_known` | check | `CHECK ((status = ANY (ARRAY['received'::text, 'accepted'::text, 'rejected'::text, 'completed'::text, 'unapplied'::text, 'failed'::text, 'returned'::text])))` | 1 |
| `incoming_payments_wallet_fk` | foreign-key | `FOREIGN KEY (organization_id, wallet_id) REFERENCES accounts.wallets(organization_id, id)` | 1 |
| `incoming_payments_keep` | trigger | `after delete or update, runs payments.refuse_changes()` | 2 |
| `incoming_payments_move_once` | trigger | `after insert or update, runs payments.move_payment_once()` | 4 |
| `incoming_payments_no_truncate` | trigger | `before truncate, runs payments.refuse_truncate()` | 1 |

### payments.payment_refunds

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `payment_refunds_amount_range` | check | `CHECK (((amount >= 1) AND (amount <= '999999999999999'::bigint)))` | 2 |
| `payment_refunds_currency` | check | `CHECK ((currency = 'COP'::text))` | 1 |
| `payment_refunds_entry` | check | `CHECK (((status = 'completed'::text) = (entry_id IS NOT NULL)))` | 1 |
| `payment_refunds_entry_fk` | foreign-key | `FOREIGN KEY (entry_id, organization_id, entry_origin_type, hold_id) REFERENCES entries(id, organization_id, origin_type, origin_id)` | 2 |
| `payment_refunds_hold_fk` | foreign-key | `FOREIGN KEY (hold_id, organization_id, hold_origin_type, id) REFERENCES holds(id, organization_id, origin_type, origin_id)` | 1 |
| `payment_refunds_message_unique` | unique | `UNIQUE (rail_message_id)` | 1 |
| `payment_refunds_payment_fk` | foreign-key | `FOREIGN KEY (payment_id, organization_id) REFERENCES payments.incoming_payments(id, organization_id)` | 1 |
| `payment_refunds_reason_known` | check | `CHECK ((reason = ANY (ARRAY['requested_by_payer'::text, 'goods_returned'::text, 'order_cancelled'::text, 'overpayment'::text, 'other'::text])))` | 1 |
| `payment_refunds_rejection` | check | `CHECK (((status = 'rejected'::text) = (rejection_reason IS NOT NULL)))` | 1 |
| `payment_refunds_rejection_reason_known` | check | `CHECK ((rejection_reason = ANY (ARRAY['AC03'::text, 'AC04'::text, 'AM02'::text, 'AM03'::text, 'AM05'::text, 'AB05'::text, 'AB06'::text, 'MS03'::text])))` | 1 |
| `payment_refunds_requested_at_is_id_time` | check | `CHECK ((NOT (requested_at IS DISTINCT FROM uuid_extract_timestamp(id))))` | 2 |
| `payment_refunds_resolution` | check | `CHECK ((((status = 'pending'::text) = (resolved_at IS NULL)) AND (resolved_at >= requested_at)))` | 2 |
| `payment_refunds_status_known` | check | `CHECK ((status = ANY (ARRAY['pending'::text, 'completed'::text, 'rejected'::text])))` | 1 |
| `payment_refunds_keep` | trigger | `after delete or update, runs payments.refuse_changes()` | 2 |
| `payment_refunds_no_truncate` | trigger | `before truncate, runs payments.refuse_truncate()` | 1 |
| `payment_refunds_resolve_once` | trigger | `after insert or update, runs payments.resolve_refund_once()` | 2 |
| `payment_refunds_within_amount` | trigger | `after insert or update, runs payments.check_refund_total()` | 4 |

### payments.payment_returns

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `payment_returns_amount_range` | check | `CHECK (((amount >= 1) AND (amount <= '999999999999999'::bigint)))` | 2 |
| `payment_returns_charges_entry` | check | `CHECK (((charges_entry_id IS NOT NULL) = ((status = 'completed'::text) AND (charges_amount > 0))))` | 2 |
| `payment_returns_charges_entry_fk` | foreign-key | `FOREIGN KEY (charges_entry_id, organization_id, charges_entry_origin_type, id) REFERENCES entries(id, organization_id, origin_type, origin_id)` | 1 |
| `payment_returns_charges_range` | check | `CHECK ((((charges_amount >= 0) AND (charges_amount <= amount)) AND ((from_status = 'completed'::text) OR (charges_amount = 0))))` | 2 |
| `payment_returns_currency` | check | `CHECK ((currency = 'COP'::text))` | 1 |
| `payment_returns_entry` | check | `CHECK (((entry_id IS NOT NULL) = ((status = 'completed'::text) AND ((hold_id IS NOT NULL) OR (from_status = 'unapplied'::text)))))` | 2 |
| `payment_returns_entry_fk` | foreign-key | `FOREIGN KEY (entry_id, organization_id, entry_origin_type, entry_origin_id) REFERENCES entries(id, organization_id, origin_type, origin_id)` | 2 |
| `payment_returns_from_status_known` | check | `CHECK ((from_status = ANY (ARRAY['completed'::text, 'unapplied'::text])))` | 1 |
| `payment_returns_hold_fk` | foreign-key | `FOREIGN KEY (hold_id, organization_id, hold_origin_type, id) REFERENCES holds(id, organization_id, origin_type, origin_id)` | 1 |
| `payment_returns_hold_where_held` | check | `CHECK (((hold_id IS NOT NULL) = ((from_status = 'completed'::text) AND (charges_amount < amount))))` | 2 |
| `payment_returns_message_unique` | unique | `UNIQUE (rail_message_id)` | 1 |
| `payment_returns_payment_fk` | foreign-key | `FOREIGN KEY (payment_id, organization_id) REFERENCES payments.incoming_payments(id, organization_id)` | 1 |
| `payment_returns_reason_known` | check | `CHECK ((reason = ANY (ARRAY['requested_by_holder'::text, 'not_recognized'::text, 'duplicate_payment'::text, 'suspected_fraud'::text, 'wallet_closed'::text, 'other'::text])))` | 1 |
| `payment_returns_rejection` | check | `CHECK (((status = 'rejected'::text) = (rejection_reason IS NOT NULL)))` | 1 |
| `payment_returns_rejection_reason_known` | check | `CHECK ((rejection_reason = ANY (ARRAY['AC03'::text, 'AC04'::text, 'AM02'::text, 'AM03'::text, 'AM05'::text, 'AB05'::text, 'AB06'::text, 'MS03'::text])))` | 1 |
| `payment_returns_requested_at_is_id_time` | check | `CHECK ((NOT (requested_at IS DISTINCT FROM uuid_extract_timestamp(id))))` | 2 |
| `payment_returns_resolution` | check | `CHECK ((((status = 'pending'::text) = (resolved_at IS NULL)) AND (resolved_at >= requested_at)))` | 2 |
| `payment_returns_status_known` | check | `CHECK ((status = ANY (ARRAY['pending'::text, 'completed'::text, 'rejected'::text])))` | 1 |
| `payment_returns_one_live` | partial-unique-index | `CREATE UNIQUE INDEX payment_returns_one_live ON payments.payment_returns USING btree (payment_id) WHERE (status = ANY (ARRAY['pending'::text, 'completed'::text]))` | 1 |
| `payment_returns_keep` | trigger | `after delete or update, runs payments.refuse_changes()` | 2 |
| `payment_returns_no_truncate` | trigger | `before truncate, runs payments.refuse_truncate()` | 1 |
| `payment_returns_payment_returned` | trigger | `after update, runs payments.check_return_completed()` | 1 |
| `payment_returns_resolve_once` | trigger | `after insert or update, runs payments.resolve_return_once()` | 2 |
| `payment_returns_without_refunds` | trigger | `after insert, runs payments.check_return_without_refunds()` | 2 |

### payments.rail_keys

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `rail_keys_sealed` | check | `CHECK ((signing_key ~ '^v1\.[a-z0-9][a-z0-9-]{0,31}\.[A-Za-z0-9_-]{38,}$'::text))` | 3 |
| `rail_keys_keep` | trigger | `after delete or update, runs payments.refuse_changes()` | 2 |
| `rail_keys_no_truncate` | trigger | `before truncate, runs payments.refuse_truncate()` | 1 |

### payments.rail_participants

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `rail_participants_id_format` | check | `CHECK ((participant_id ~ '^[0-9]{6}$'::text))` | 1 |
| `rail_participants_id_unique` | unique | `UNIQUE (participant_id)` | 1 |
| `rail_participants_keep` | trigger | `after delete or update, runs payments.refuse_changes()` | 1 |
| `rail_participants_no_truncate` | trigger | `before truncate, runs payments.refuse_truncate()` | 1 |

### payments.wallet_keys

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `wallet_keys_activated` | check | `CHECK (((status = ANY (ARRAY['active'::text, 'cancelling'::text, 'cancelled'::text])) = (activated_at IS NOT NULL)))` | 1 |
| `wallet_keys_cancelled` | check | `CHECK (((status = 'cancelled'::text) = (cancelled_at IS NOT NULL)))` | 2 |
| `wallet_keys_cancelling` | check | `CHECK ((((status = ANY (ARRAY['cancelling'::text, 'cancelled'::text])) = (cancel_requested_at IS NOT NULL)) AND ((status = ANY (ARRAY['cancelling'::text, 'cancelled'::text])) = (cancelled_by IS NOT NULL))))` | 4 |
| `wallet_keys_created_at_is_id_time` | check | `CHECK ((NOT (created_at IS DISTINCT FROM uuid_extract_timestamp(id))))` | 2 |
| `wallet_keys_refusal_known` | check | `CHECK ((refusal = ANY (ARRAY['taken'::text, 'no_answer'::text])))` | 1 |
| `wallet_keys_refused` | check | `CHECK ((((status = 'refused'::text) = (refused_at IS NOT NULL)) AND ((status = 'refused'::text) = (refusal IS NOT NULL))))` | 4 |
| `wallet_keys_status_known` | check | `CHECK ((status = ANY (ARRAY['pending'::text, 'active'::text, 'cancelling'::text, 'cancelled'::text, 'refused'::text])))` | 1 |
| `wallet_keys_type_known` | check | `CHECK ((key_type = ANY (ARRAY['document'::text, 'mobile'::text, 'email'::text, 'alphanumeric'::text, 'merchant_code'::text])))` | 1 |
| `wallet_keys_value_format` | check | `CHECK ( CASE key_type WHEN 'document'::text THEN (key_value ~ '^([1-9][0-9]{2,9}\|[0-9]{5,15}-[0-9]\|[A-Z0-9]{5,20})$'::text) WHEN 'mobile'::text THEN (key_value ~ '^3[0-9]{9}$'::text) WHEN 'email'::text THEN ((char_length(key_value) <= 64) AND (key_value = lower(key_value)) AND (key_value ~ '^[^@\s]+@[^@\s]+\.[^@\s]+$'::text)) WHEN 'alphanumeric'::text THEN (key_value ~ '^@[a-z0-9]{4,19}$'::text) WHEN 'merchant_code'::text THEN (key_value ~ '^[0-9]{10}$'::text) ELSE false END)` | 4 |
| `wallet_keys_wallet_fk` | foreign-key | `FOREIGN KEY (organization_id, wallet_id) REFERENCES accounts.wallets(organization_id, id)` | 1 |
| `wallet_keys_live` | partial-unique-index | `CREATE UNIQUE INDEX wallet_keys_live ON payments.wallet_keys USING btree (organization_id, key_type, key_value) WHERE (status = ANY (ARRAY['pending'::text, 'active'::text, 'cancelling'::text]))` | 2 |
| `wallet_keys_keep` | trigger | `after delete or update, runs payments.refuse_changes()` | 2 |
| `wallet_keys_move_once` | trigger | `after insert or update, runs payments.move_key_once()` | 4 |
| `wallet_keys_no_truncate` | trigger | `before truncate, runs payments.refuse_truncate()` | 1 |
| `wallet_keys_set_once` | trigger | `after update, runs payments.keep_set_once()` | 4 |

## payouts

### payouts.bank_answers

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `bank_answers_answer_known` | check | `CHECK ((answer = ANY (ARRAY['paid'::text, 'rejected'::text, 'returned'::text])))` | 1 |
| `bank_answers_outcome_known` | check | `CHECK ((outcome = ANY (ARRAY['applied'::text, 'repeated'::text, 'contradictory'::text, 'unknown'::text, 'waiting'::text])))` | 1 |
| `bank_answers_payout` | check | `CHECK (((outcome = 'unknown'::text) = (payout_id IS NULL)))` | 2 |
| `bank_answers_position_range` | check | `CHECK (("position" >= 1))` | 2 |
| `bank_answers_reason_known` | check | `CHECK ((reason = ANY (ARRAY['AC01'::text, 'AC04'::text, 'AC06'::text, 'AM04'::text, 'RC01'::text, 'MS03'::text])))` | 1 |
| `bank_answers_keep` | trigger | `after delete or update, runs payouts.refuse_changes()` | 2 |
| `bank_answers_no_truncate` | trigger | `before truncate, runs payouts.refuse_truncate()` | 1 |

### payouts.bank_cursors

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `bank_cursors_last_sequence` | check | `CHECK ((last_sequence >= 0))` | 1 |
| `bank_cursors_keep` | trigger | `after delete or update, runs payouts.refuse_changes()` | 3 |
| `bank_cursors_no_truncate` | trigger | `before truncate, runs payouts.refuse_truncate()` | 1 |

### payouts.bank_files

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `bank_files_applied` | check | `CHECK (((status = 'received'::text) = (applied_at IS NULL)))` | 1 |
| `bank_files_bank_id_unique` | unique | `UNIQUE (organization_id, bank_file_id)` | 1 |
| `bank_files_fingerprint` | check | `CHECK ((sha256 = sha256(content)))` | 1 |
| `bank_files_received_at_is_id_time` | check | `CHECK ((NOT (received_at IS DISTINCT FROM uuid_extract_timestamp(id))))` | 2 |
| `bank_files_sequence_unique` | unique | `UNIQUE (organization_id, sequence)` | 1 |
| `bank_files_status_known` | check | `CHECK ((status = ANY (ARRAY['received'::text, 'applied'::text, 'repeated'::text, 'unreadable'::text])))` | 1 |
| `bank_files_type_known` | check | `CHECK ((file_type = ANY (ARRAY['pain.002.001.10'::text, 'camt.054.001.08'::text])))` | 1 |
| `bank_files_one_applied` | partial-unique-index | `CREATE UNIQUE INDEX bank_files_one_applied ON payouts.bank_files USING btree (organization_id, message_id) WHERE (status = 'applied'::text)` | 2 |
| `bank_files_keep` | trigger | `after delete or update, runs payouts.refuse_changes()` | 2 |
| `bank_files_no_truncate` | trigger | `before truncate, runs payouts.refuse_truncate()` | 1 |

### payouts.batch_counters

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `batch_counters_last_number` | check | `CHECK ((last_number >= 0))` | 1 |
| `batch_counters_keep` | trigger | `after delete or update, runs payouts.refuse_changes()` | 1 |
| `batch_counters_no_truncate` | trigger | `before truncate, runs payouts.refuse_truncate()` | 1 |

### payouts.batches

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `batches_answered` | check | `CHECK (((status = 'answered'::text) = (answered_at IS NOT NULL)))` | 1 |
| `batches_attempts` | check | `CHECK (((send_attempts >= 0) AND (status_queries >= 0)))` | 2 |
| `batches_closed_at_is_id_time` | check | `CHECK ((NOT (closed_at IS DISTINCT FROM uuid_extract_timestamp(id))))` | 2 |
| `batches_control_sum_range` | check | `CHECK (((control_sum >= 1) AND (control_sum <= '9007199254740991'::bigint)))` | 3 |
| `batches_count_range` | check | `CHECK (((payout_count >= 1) AND (payout_count <= 10000)))` | 3 |
| `batches_currency` | check | `CHECK ((currency = 'COP'::text))` | 1 |
| `batches_cutoff_known` | check | `CHECK ((cutoff = ANY (ARRAY['scheduled'::text, 'manual'::text])))` | 1 |
| `batches_file_fingerprint` | check | `CHECK ((file_sha256 = sha256(file_content)))` | 1 |
| `batches_in_order` | check | `CHECK (((sent_at >= closed_at) AND (answered_at >= sent_at)))` | 2 |
| `batches_message_unique` | unique | `UNIQUE (message_id)` | 1 |
| `batches_number_positive` | check | `CHECK ((number >= 1))` | 1 |
| `batches_number_unique` | unique | `UNIQUE (organization_id, number)` | 1 |
| `batches_participant_format` | check | `CHECK ((participant_id ~ '^[0-9]{6}$'::text))` | 1 |
| `batches_payout_key` | unique | `UNIQUE (id, organization_id)` | 1 |
| `batches_sent` | check | `CHECK ((((status = ANY (ARRAY['sent'::text, 'answered'::text])) = (sent_at IS NOT NULL)) AND ((status = ANY (ARRAY['sent'::text, 'answered'::text])) = (bank_file_id IS NOT NULL))))` | 3 |
| `batches_status_known` | check | `CHECK ((status = ANY (ARRAY['closed'::text, 'sent'::text, 'answered'::text])))` | 1 |
| `batches_checked` | trigger | `after insert, runs payouts.check_batch()` | 1 |
| `batches_keep` | trigger | `after delete or update, runs payouts.refuse_changes()` | 2 |
| `batches_move_once` | trigger | `after insert or update, runs payouts.move_batch_once()` | 4 |
| `batches_no_truncate` | trigger | `before truncate, runs payouts.refuse_truncate()` | 1 |

### payouts.destinations

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `destinations_account_number_format` | check | `CHECK ((account_number ~ '^[0-9]{6,20}$'::text))` | 4 |
| `destinations_account_type_known` | check | `CHECK ((account_type = ANY (ARRAY['savings'::text, 'checking'::text])))` | 1 |
| `destinations_bank_code_format` | check | `CHECK ((bank_code ~ '^[0-9]{4}$'::text))` | 1 |
| `destinations_bank_name_length` | check | `CHECK (((char_length(bank_name) >= 1) AND (char_length(bank_name) <= 140)))` | 2 |
| `destinations_created_at_is_id_time` | check | `CHECK ((NOT (created_at IS DISTINCT FROM uuid_extract_timestamp(id))))` | 2 |
| `destinations_deactivated` | check | `CHECK ((((status = 'inactive'::text) = (deactivated_at IS NOT NULL)) AND ((status = 'inactive'::text) = (deactivated_by IS NOT NULL)) AND ((deactivated_at IS NULL) OR (deactivated_at >= created_at))))` | 4 |
| `destinations_document_number_format` | check | `CHECK ( CASE holder_document_type WHEN 'cc'::text THEN (holder_document_number ~ '^[1-9][0-9]{2,9}$'::text) WHEN 'ce'::text THEN (holder_document_number ~ '^[1-9][0-9]{2,9}$'::text) WHEN 'nit'::text THEN (holder_document_number ~ '^[0-9]{5,15}-[0-9]$'::text) WHEN 'pp'::text THEN (holder_document_number ~ '^[A-Z0-9]{5,20}$'::text) ELSE false END)` | 1 |
| `destinations_document_type_known` | check | `CHECK ((holder_document_type = ANY (ARRAY['cc'::text, 'ce'::text, 'nit'::text, 'pp'::text])))` | 1 |
| `destinations_holder_name_length` | check | `CHECK (((char_length(holder_name) >= 1) AND (char_length(holder_name) <= 120)))` | 2 |
| `destinations_payout_key` | unique | `UNIQUE (id, organization_id, wallet_id)` | 1 |
| `destinations_status_known` | check | `CHECK ((status = ANY (ARRAY['active'::text, 'inactive'::text])))` | 1 |
| `destinations_wallet_fk` | foreign-key | `FOREIGN KEY (organization_id, wallet_id) REFERENCES accounts.wallets(organization_id, id)` | 1 |
| `destinations_one_active` | partial-unique-index | `CREATE UNIQUE INDEX destinations_one_active ON payouts.destinations USING btree (wallet_id, bank_code, account_number) WHERE (status = 'active'::text)` | 2 |
| `destinations_deactivated_once` | trigger | `after update, runs payouts.deactivate_destination_once()` | 3 |
| `destinations_keep` | trigger | `after delete or update, runs payouts.refuse_changes()` | 2 |
| `destinations_no_truncate` | trigger | `before truncate, runs payouts.refuse_truncate()` | 1 |

### payouts.payouts

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `payouts_amount_range` | check | `CHECK (((amount >= 1) AND (amount <= '999999999999999'::bigint)))` | 3 |
| `payouts_answer_key` | unique | `UNIQUE (id, organization_id)` | 1 |
| `payouts_answered` | check | `CHECK (((status = ANY (ARRAY['paid'::text, 'rejected'::text, 'returned'::text])) = (answer_message_id IS NOT NULL)))` | 1 |
| `payouts_batch_fk` | foreign-key | `FOREIGN KEY (batch_id, organization_id) REFERENCES payouts.batches(id, organization_id)` | 1 |
| `payouts_batch_position_range` | check | `CHECK ((batch_position >= 1))` | 1 |
| `payouts_batch_position_unique` | unique | `UNIQUE (batch_id, batch_position)` | 1 |
| `payouts_batched` | check | `CHECK ((((status = ANY (ARRAY['batched'::text, 'sent'::text, 'paid'::text, 'rejected'::text, 'returned'::text])) = (batch_id IS NOT NULL)) AND ((batch_id IS NULL) = (batch_position IS NULL)) AND ((batch_id IS NULL) = (batched_at IS NULL))))` | 2 |
| `payouts_cancellation_entry_fk` | foreign-key | `FOREIGN KEY (cancellation_entry_id, organization_id, cancellation_entry_kind, id) REFERENCES entries(id, organization_id, kind, origin_id)` | 1 |
| `payouts_cancelled` | check | `CHECK ((((status = 'cancelled'::text) = (cancelled_at IS NOT NULL)) AND ((status = 'cancelled'::text) = (cancelled_by IS NOT NULL)) AND ((status = 'cancelled'::text) = (cancellation_entry_id IS NOT NULL))))` | 2 |
| `payouts_credited_back` | check | `CHECK (((status = ANY (ARRAY['cancelled'::text, 'rejected'::text, 'returned'::text])) = (credited_to IS NOT NULL)))` | 2 |
| `payouts_credited_to_known` | check | `CHECK ((credited_to = ANY (ARRAY['wallet'::text, 'payouts_to_return'::text])))` | 1 |
| `payouts_currency` | check | `CHECK ((currency = 'COP'::text))` | 1 |
| `payouts_destination_fk` | foreign-key | `FOREIGN KEY (destination_id, organization_id, wallet_id) REFERENCES payouts.destinations(id, organization_id, wallet_id)` | 1 |
| `payouts_in_order` | check | `CHECK (((batched_at >= requested_at) AND (sent_at >= batched_at) AND (paid_at >= sent_at) AND (rejected_at >= sent_at) AND (returned_at >= paid_at) AND (cancelled_at >= requested_at)))` | 3 |
| `payouts_paid` | check | `CHECK ((((status = ANY (ARRAY['paid'::text, 'returned'::text])) = (paid_at IS NOT NULL)) AND ((status = ANY (ARRAY['paid'::text, 'returned'::text])) = (settlement_entry_id IS NOT NULL))))` | 2 |
| `payouts_reason_known` | check | `CHECK ((reason = ANY (ARRAY['AC01'::text, 'AC04'::text, 'AC06'::text, 'AM04'::text, 'RC01'::text, 'MS03'::text])))` | 1 |
| `payouts_reason_where_answered` | check | `CHECK (((status = ANY (ARRAY['rejected'::text, 'returned'::text])) = (reason IS NOT NULL)))` | 2 |
| `payouts_rejected` | check | `CHECK ((((status = 'rejected'::text) = (rejected_at IS NOT NULL)) AND ((status = 'rejected'::text) = (rejection_entry_id IS NOT NULL))))` | 2 |
| `payouts_rejection_entry_fk` | foreign-key | `FOREIGN KEY (rejection_entry_id, organization_id, rejection_entry_kind, id) REFERENCES entries(id, organization_id, kind, origin_id)` | 1 |
| `payouts_request_entry_fk` | foreign-key | `FOREIGN KEY (request_entry_id, organization_id, request_entry_kind, id) REFERENCES entries(id, organization_id, kind, origin_id)` | 2 |
| `payouts_requested_at_is_id_time` | check | `CHECK ((NOT (requested_at IS DISTINCT FROM uuid_extract_timestamp(id))))` | 2 |
| `payouts_return_entry_fk` | foreign-key | `FOREIGN KEY (return_entry_id, organization_id, return_entry_kind, id) REFERENCES entries(id, organization_id, kind, origin_id)` | 1 |
| `payouts_returned` | check | `CHECK ((((status = 'returned'::text) = (returned_at IS NOT NULL)) AND ((status = 'returned'::text) = (return_entry_id IS NOT NULL)) AND ((status = 'returned'::text) = (return_message_id IS NOT NULL))))` | 2 |
| `payouts_sent` | check | `CHECK (((status = ANY (ARRAY['sent'::text, 'paid'::text, 'rejected'::text, 'returned'::text])) = (sent_at IS NOT NULL)))` | 1 |
| `payouts_settlement_entry_fk` | foreign-key | `FOREIGN KEY (settlement_entry_id, organization_id, settlement_entry_kind, id) REFERENCES entries(id, organization_id, kind, origin_id)` | 1 |
| `payouts_status_known` | check | `CHECK ((status = ANY (ARRAY['requested'::text, 'cancelled'::text, 'batched'::text, 'sent'::text, 'paid'::text, 'rejected'::text, 'returned'::text])))` | 1 |
| `payouts_wallet_fk` | foreign-key | `FOREIGN KEY (organization_id, wallet_id) REFERENCES accounts.wallets(organization_id, id)` | 1 |
| `payouts_keep` | trigger | `after delete or update, runs payouts.refuse_changes()` | 2 |
| `payouts_move_once` | trigger | `after insert or update, runs payouts.move_payout_once()` | 5 |
| `payouts_no_truncate` | trigger | `before truncate, runs payouts.refuse_truncate()` | 1 |
| `payouts_set_once` | trigger | `after update, runs payouts.keep_set_once()` | 6 |

### payouts.waiting_returns

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `waiting_returns_applied` | check | `CHECK ((applied_at >= received_at))` | 1 |
| `waiting_returns_payout_fk` | foreign-key | `FOREIGN KEY (payout_id, organization_id) REFERENCES payouts.payouts(id, organization_id)` | 2 |
| `waiting_returns_reason_known` | check | `CHECK ((reason = ANY (ARRAY['AC01'::text, 'AC04'::text, 'AC06'::text, 'AM04'::text, 'RC01'::text, 'MS03'::text])))` | 1 |
| `waiting_returns_keep` | trigger | `after delete or update, runs payouts.refuse_changes()` | 2 |
| `waiting_returns_no_truncate` | trigger | `before truncate, runs payouts.refuse_truncate()` | 1 |

## pricing

### pricing.fee_tariffs

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `fee_tariffs_bounds_in_order` | check | `CHECK ((minimum_amount <= maximum_amount))` | 1 |
| `fee_tariffs_effective_from_is_id_time` | check | `CHECK ((NOT (effective_from IS DISTINCT FROM uuid_extract_timestamp(id))))` | 2 |
| `fee_tariffs_fixed_range` | check | `CHECK (((fixed_amount >= 0) AND (fixed_amount <= '999999999999999'::bigint)))` | 2 |
| `fee_tariffs_maximum_range` | check | `CHECK (((maximum_amount >= 0) AND (maximum_amount <= '999999999999999'::bigint)))` | 1 |
| `fee_tariffs_minimum_range` | check | `CHECK (((minimum_amount >= 0) AND (minimum_amount <= '999999999999999'::bigint)))` | 1 |
| `fee_tariffs_organization_key` | unique | `UNIQUE (id, organization_id)` | 1 |
| `fee_tariffs_rail_known` | check | `CHECK ((rail = 'instant'::text))` | 1 |
| `fee_tariffs_rate_range` | check | `CHECK (((rate >= 0) AND (rate <= 100000)))` | 3 |
| `fee_tariffs_shape` | check | `CHECK (((enabled AND (rate IS NOT NULL) AND (fixed_amount IS NOT NULL)) OR ((NOT enabled) AND (rate IS NULL) AND (fixed_amount IS NULL) AND (minimum_amount IS NULL) AND (maximum_amount IS NULL))))` | 2 |
| `fee_tariffs_wallet_fk` | foreign-key | `FOREIGN KEY (organization_id, wallet_id) REFERENCES accounts.wallets(organization_id, id)` | 1 |
| `fee_tariffs_series` | unique-index | `CREATE UNIQUE INDEX fee_tariffs_series ON pricing.fee_tariffs USING btree (organization_id, rail, COALESCE(wallet_id, '00000000-0000-0000-0000-000000000000'::uuid), effective_from)` | 1 |
| `fee_tariffs_keep` | trigger | `after delete or update, runs pricing.refuse_changes()` | 2 |
| `fee_tariffs_no_truncate` | trigger | `before truncate, runs pricing.refuse_truncate()` | 1 |

### pricing.payment_charge_lines

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `payment_charge_lines_amounts` | check | `CHECK (((calculated_amount >= 0) AND ((amount >= 0) AND (amount <= calculated_amount))))` | 2 |
| `payment_charge_lines_base_range` | check | `CHECK (((base >= 0) AND (base <= '999999999999999'::bigint)))` | 2 |
| `payment_charge_lines_concept_known` | check | `CHECK ((concept = ANY (ARRAY['fee'::text, 'vat'::text, 'withholding'::text])))` | 1 |
| `payment_charge_lines_fee_fk` | foreign-key | `FOREIGN KEY (fee_tariff_id, organization_id) REFERENCES pricing.fee_tariffs(id, organization_id)` | 1 |
| `payment_charge_lines_number_in_range` | check | `CHECK (((line_no >= 1) AND (line_no <= charge_count)))` | 2 |
| `payment_charge_lines_payment_fk` | foreign-key | `FOREIGN KEY (organization_id, payment_id, charge_count) REFERENCES pricing.payment_charges(organization_id, payment_id, charge_count)` | 1 |
| `payment_charge_lines_rate_range` | check | `CHECK (((rate >= 0) AND (rate <= 100000)))` | 2 |
| `payment_charge_lines_vat_fk` | foreign-key | `FOREIGN KEY (vat_rate_id, organization_id) REFERENCES pricing.vat_rates(id, organization_id)` | 1 |
| `payment_charge_lines_version` | check | `CHECK ((((concept = 'fee'::text) = (fee_tariff_id IS NOT NULL)) AND ((concept = 'vat'::text) = (vat_rate_id IS NOT NULL)) AND ((concept = 'withholding'::text) = (withholding_version_id IS NOT NULL)) AND ((concept = 'withholding'::text) = (withholding_rule_id IS NOT NULL))))` | 5 |
| `payment_charge_lines_withholding_fk` | foreign-key | `FOREIGN KEY (withholding_version_id, organization_id, withholding_rule_id) REFERENCES pricing.withholding_rule_versions(id, organization_id, rule_id)` | 1 |
| `payment_charge_lines_keep` | trigger | `after delete or update, runs pricing.refuse_changes()` | 2 |
| `payment_charge_lines_no_truncate` | trigger | `before truncate, runs pricing.refuse_truncate()` | 1 |

### pricing.payment_charges

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `payment_charges_amount_range` | check | `CHECK (((amount >= 1) AND (amount <= '999999999999999'::bigint)))` | 2 |
| `payment_charges_count_range` | check | `CHECK (((charge_count >= 0) AND (charge_count <= 12)))` | 3 |
| `payment_charges_currency` | check | `CHECK ((currency = 'COP'::text))` | 1 |
| `payment_charges_customers_pay_nothing` | check | `CHECK (((holder_kind = 'merchant'::text) OR ((charge_count = 0) AND (release_delay_seconds = 0) AND (release_delay_id IS NULL))))` | 2 |
| `payment_charges_holder_kind_known` | check | `CHECK ((holder_kind = ANY (ARRAY['customer'::text, 'merchant'::text])))` | 1 |
| `payment_charges_line_key` | unique | `UNIQUE (organization_id, payment_id, charge_count)` | 1 |
| `payment_charges_net_range` | check | `CHECK (((net_amount >= 0) AND (net_amount <= amount)))` | 2 |
| `payment_charges_rail_known` | check | `CHECK ((rail = 'instant'::text))` | 1 |
| `payment_charges_release_delay_fk` | foreign-key | `FOREIGN KEY (release_delay_id, organization_id) REFERENCES pricing.release_delays(id, organization_id)` | 1 |
| `payment_charges_release_range` | check | `CHECK (((release_delay_seconds = 0) OR ((release_delay_seconds >= 60) AND (release_delay_seconds <= 2592000))))` | 3 |
| `payment_charges_undone` | check | `CHECK ((((undone_at IS NULL) = (undone_by IS NULL)) AND (undone_at >= credited_at)))` | 2 |
| `payment_charges_wallet_fk` | foreign-key | `FOREIGN KEY (organization_id, wallet_id) REFERENCES accounts.wallets(organization_id, id)` | 1 |
| `payment_charges_checked` | trigger | `after insert, runs pricing.check_payment_charges()` | 4 |
| `payment_charges_keep` | trigger | `after delete or update, runs pricing.refuse_changes()` | 2 |
| `payment_charges_no_truncate` | trigger | `before truncate, runs pricing.refuse_truncate()` | 1 |
| `payment_charges_undone_once` | trigger | `after update, runs pricing.undo_charges_once()` | 2 |

### pricing.release_delays

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `release_delays_effective_from_is_id_time` | check | `CHECK ((NOT (effective_from IS DISTINCT FROM uuid_extract_timestamp(id))))` | 2 |
| `release_delays_organization_key` | unique | `UNIQUE (id, organization_id)` | 1 |
| `release_delays_range` | check | `CHECK (((delay_seconds = 0) OR ((delay_seconds >= 60) AND (delay_seconds <= 2592000))))` | 4 |
| `release_delays_shape` | check | `CHECK (((enabled = (delay_seconds IS NOT NULL)) AND (enabled OR (wallet_id IS NOT NULL))))` | 2 |
| `release_delays_wallet_fk` | foreign-key | `FOREIGN KEY (organization_id, wallet_id) REFERENCES accounts.wallets(organization_id, id)` | 1 |
| `release_delays_series` | unique-index | `CREATE UNIQUE INDEX release_delays_series ON pricing.release_delays USING btree (organization_id, COALESCE(wallet_id, '00000000-0000-0000-0000-000000000000'::uuid), effective_from)` | 1 |
| `release_delays_keep` | trigger | `after delete or update, runs pricing.refuse_changes()` | 2 |
| `release_delays_no_truncate` | trigger | `before truncate, runs pricing.refuse_truncate()` | 1 |

### pricing.vat_rates

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `vat_rates_effective_from_is_id_time` | check | `CHECK ((NOT (effective_from IS DISTINCT FROM uuid_extract_timestamp(id))))` | 2 |
| `vat_rates_organization_key` | unique | `UNIQUE (id, organization_id)` | 1 |
| `vat_rates_rate_range` | check | `CHECK (((rate >= 0) AND (rate <= 100000)))` | 3 |
| `vat_rates_series` | unique | `UNIQUE (organization_id, effective_from)` | 1 |
| `vat_rates_keep` | trigger | `after delete or update, runs pricing.refuse_changes()` | 2 |
| `vat_rates_no_truncate` | trigger | `before truncate, runs pricing.refuse_truncate()` | 1 |

### pricing.withholding_agents

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `withholding_agents_address_length` | check | `CHECK ((((char_length(address) >= 1) AND (char_length(address) <= 200)) AND (address = btrim(address))))` | 2 |
| `withholding_agents_city_length` | check | `CHECK ((((char_length(city) >= 1) AND (char_length(city) <= 100)) AND (city = btrim(city))))` | 2 |
| `withholding_agents_effective_from_is_id_time` | check | `CHECK ((NOT (effective_from IS DISTINCT FROM uuid_extract_timestamp(id))))` | 2 |
| `withholding_agents_legal_name_length` | check | `CHECK ((((char_length(legal_name) >= 1) AND (char_length(legal_name) <= 200)) AND (legal_name = btrim(legal_name))))` | 2 |
| `withholding_agents_nit_format` | check | `CHECK ((nit ~ '^[0-9]{5,15}-[0-9]$'::text))` | 2 |
| `withholding_agents_series` | unique | `UNIQUE (organization_id, effective_from)` | 1 |
| `withholding_agents_keep` | trigger | `after delete or update, runs pricing.refuse_changes()` | 2 |
| `withholding_agents_no_truncate` | trigger | `before truncate, runs pricing.refuse_truncate()` | 1 |

### pricing.withholding_rule_versions

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `withholding_rule_versions_charge_key` | unique | `UNIQUE (id, organization_id, rule_id)` | 1 |
| `withholding_rule_versions_effective_from_is_id_time` | check | `CHECK ((NOT (effective_from IS DISTINCT FROM uuid_extract_timestamp(id))))` | 2 |
| `withholding_rule_versions_name_length` | check | `CHECK ((((char_length(name) >= 1) AND (char_length(name) <= 120)) AND (name = btrim(name))))` | 2 |
| `withholding_rule_versions_rate_range` | check | `CHECK (((rate >= 1) AND (rate <= 100000)))` | 3 |
| `withholding_rule_versions_rule_fk` | foreign-key | `FOREIGN KEY (rule_id, organization_id) REFERENCES pricing.withholding_rules(id, organization_id)` | 1 |
| `withholding_rule_versions_series` | unique | `UNIQUE (rule_id, effective_from)` | 1 |
| `withholding_rule_versions_checked` | trigger | `after insert, runs pricing.check_withholding_rules()` | 3 |
| `withholding_rule_versions_keep` | trigger | `after delete or update, runs pricing.refuse_changes()` | 2 |
| `withholding_rule_versions_no_truncate` | trigger | `before truncate, runs pricing.refuse_truncate()` | 1 |

### pricing.withholding_rules

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `withholding_rules_created_at_is_id_time` | check | `CHECK ((NOT (created_at IS DISTINCT FROM uuid_extract_timestamp(id))))` | 2 |
| `withholding_rules_organization_key` | unique | `UNIQUE (id, organization_id)` | 1 |
| `withholding_rules_tax_known` | check | `CHECK ((tax = ANY (ARRAY['income'::text, 'vat'::text, 'ica'::text])))` | 1 |
| `withholding_rules_keep` | trigger | `after delete or update, runs pricing.refuse_changes()` | 2 |
| `withholding_rules_no_truncate` | trigger | `before truncate, runs pricing.refuse_truncate()` | 1 |

## rail

### rail.directory_keys

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `directory_keys_cancelled` | check | `CHECK (((status = 'cancelled'::text) = (cancelled_at IS NOT NULL)))` | 2 |
| `directory_keys_merchant_code` | check | `CHECK (((key_type <> 'merchant_code'::text) OR merchant))` | 1 |
| `directory_keys_status_known` | check | `CHECK ((status = ANY (ARRAY['active'::text, 'cancelled'::text])))` | 1 |
| `directory_keys_type_known` | check | `CHECK ((key_type = ANY (ARRAY['document'::text, 'mobile'::text, 'email'::text, 'alphanumeric'::text, 'merchant_code'::text])))` | 1 |
| `directory_keys_one_owner` | partial-unique-index | `CREATE UNIQUE INDEX directory_keys_one_owner ON rail.directory_keys USING btree (key_type, key_value) WHERE (status = 'active'::text)` | 2 |

### rail.faults

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `faults_copies_range` | check | `CHECK (((copies >= 2) AND (copies <= 20)))` | 3 |
| `faults_kind_known` | check | `CHECK ((kind = ANY (ARRAY['reject'::text, 'slow_delivery'::text, 'slow_confirmation'::text, 'duplicate'::text, 'drop_response'::text, 'drop_confirmation'::text])))` | 1 |
| `faults_mode_known` | check | `CHECK ((mode = ANY (ARRAY['off'::text, 'next'::text, 'on'::text])))` | 1 |
| `faults_seconds_range` | check | `CHECK (((seconds >= 0) AND (seconds <= 120)))` | 3 |

### rail.mailbox

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `mailbox_sequence_positive` | check | `CHECK ((sequence >= 1))` | 1 |
| `mailbox_keep` | trigger | `after delete or update, runs rail.keep_rows()` | 2 |

### rail.mailbox_faults

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `mailbox_faults_kind_known` | check | `CHECK ((kind = 'repeated_file'::text))` | 1 |
| `mailbox_faults_mode_known` | check | `CHECK ((mode = ANY (ARRAY['off'::text, 'next'::text, 'on'::text])))` | 1 |
| `mailbox_faults_keep` | trigger | `after delete or update, runs rail.keep_rows()` | 2 |

### rail.participants

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `participants_delivery` | check | `CHECK ((((kind = 'ledger'::text) = (delivery_url IS NOT NULL)) AND ((kind = 'ledger'::text) = (reference IS NOT NULL))))` | 5 |
| `participants_id_format` | check | `CHECK ((id ~ '^[0-9]{6}$'::text))` | 1 |
| `participants_key_sealed` | check | `CHECK ((((kind = 'ledger'::text) = (signing_key IS NOT NULL)) AND ((signing_key IS NULL) OR (signing_key ~ '^v1\.[a-z0-9][a-z0-9-]{0,31}\.[A-Za-z0-9_-]{38,}$'::text))))` | 4 |
| `participants_kind_known` | check | `CHECK ((kind = ANY (ARRAY['ledger'::text, 'external'::text])))` | 1 |
| `participants_name_length` | check | `CHECK (((char_length(name) >= 1) AND (char_length(name) <= 140)))` | 3 |
| `participants_reference_unique` | unique | `UNIQUE (reference)` | 1 |

### rail.positions

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `positions_totals` | check | `CHECK (((received >= 0) AND (sent >= 0)))` | 2 |

### rail.returns

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `returns_message_unique` | unique | `UNIQUE (participant_id, message_id)` | 1 |
| `returns_rejection` | check | `CHECK (((status = 'rejected'::text) = (rejection_reason IS NOT NULL)))` | 2 |
| `returns_rejection_known` | check | `CHECK ((rejection_reason = ANY (ARRAY['AC03'::text, 'AC04'::text, 'AM02'::text, 'AM03'::text, 'AM05'::text, 'AB05'::text, 'AB06'::text, 'MS03'::text])))` | 1 |
| `returns_settled_shape` | check | `CHECK (((status <> 'settled'::text) OR ((transfer_id IS NOT NULL) AND (currency = 'COP'::text) AND ((amount >= 1) AND (amount <= '999999999999999'::bigint)))))` | 4 |
| `returns_status_known` | check | `CHECK ((status = ANY (ARRAY['settled'::text, 'rejected'::text])))` | 1 |
| `returns_checked` | trigger | `after insert or delete or update, runs rail.check_return()` | 6 |

### rail.settlement_closes

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `settlement_closes_counts` | check | `CHECK (((files >= 0) AND (lines >= 0) AND (differences >= 0)))` | 1 |
| `settlement_closes_in_order` | check | `CHECK ((next_date = (settlement_date + 1)))` | 1 |
| `settlement_closes_keep` | trigger | `after delete or update, runs rail.keep_rows()` | 2 |

### rail.settlement_day

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `settlement_day_closes` | check | `CHECK ((closes >= 0))` | 1 |
| `settlement_day_one_row` | check | `CHECK (id)` | 1 |
| `settlement_day_keep` | trigger | `after delete or update, runs rail.keep_rows()` | 2 |

### rail.settlements

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `settlements_amount_range` | check | `CHECK (((amount >= 1) AND (amount <= '999999999999999'::bigint)))` | 3 |
| `settlements_currency` | check | `CHECK ((currency = 'COP'::text))` | 1 |
| `settlements_kind_known` | check | `CHECK ((kind = ANY (ARRAY['transfer'::text, 'return'::text])))` | 1 |
| `settlements_return_shape` | check | `CHECK (((kind <> 'return'::text) OR ((direction = 'debit'::text) AND (return_id IS NOT NULL) AND (NOT (original_transaction_id IS DISTINCT FROM (transfer_id)::text)))))` | 3 |
| `settlements_transfer_shape` | check | `CHECK (((kind <> 'transfer'::text) OR ((direction = 'credit'::text) AND (return_id IS NULL) AND (reference = (transfer_id)::text) AND (original_transaction_id IS NULL))))` | 2 |
| `settlements_return_once` | partial-unique-index | `CREATE UNIQUE INDEX settlements_return_once ON rail.settlements USING btree (return_id) WHERE (kind = 'return'::text)` | 1 |
| `settlements_transfer_once` | partial-unique-index | `CREATE UNIQUE INDEX settlements_transfer_once ON rail.settlements USING btree (transfer_id) WHERE (kind = 'transfer'::text)` | 1 |
| `settlements_keep` | trigger | `after delete or update, runs rail.keep_rows()` | 2 |

### rail.statement_differences

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `statement_differences_applied` | check | `CHECK (((applied = (reference IS NOT NULL)) AND (applied = (note IS NULL))))` | 1 |
| `statement_differences_kind_known` | check | `CHECK ((kind = ANY (ARRAY['omitted'::text, 'phantom'::text, 'altered'::text, 'duplicate'::text, 'late'::text])))` | 1 |
| `statement_differences_shape` | check | `CHECK (((NOT applied) OR ((kind = 'phantom'::text) AND (settlement_id IS NULL) AND (settled_amount IS NULL) AND (file_amount IS NOT NULL)) OR ((kind = ANY (ARRAY['omitted'::text, 'late'::text])) AND (settlement_id IS NOT NULL) AND (file_amount IS NULL)) OR ((kind = ANY (ARRAY['altered'::text, 'duplicate'::text])) AND (settlement_id IS NOT NULL) AND (file_amount IS NOT NULL))))` | 2 |
| `statement_differences_settlement_once` | partial-unique-index | `CREATE UNIQUE INDEX statement_differences_settlement_once ON rail.statement_differences USING btree (settlement_id) WHERE (settlement_id IS NOT NULL)` | 1 |
| `statement_differences_keep` | trigger | `after delete or update, runs rail.keep_rows()` | 2 |

### rail.statement_lines

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `statement_lines_amount_range` | check | `CHECK (((amount >= 1) AND (amount <= '999999999999999'::bigint)))` | 2 |
| `statement_lines_copy` | check | `CHECK (((NOT copy) OR (settlement_id IS NOT NULL)))` | 1 |
| `statement_lines_direction` | check | `CHECK (((kind = 'transfer'::text) = (direction = 'credit'::text)))` | 1 |
| `statement_lines_direction_known` | check | `CHECK ((direction = ANY (ARRAY['credit'::text, 'debit'::text])))` | 1 |
| `statement_lines_kind_known` | check | `CHECK ((kind = ANY (ARRAY['transfer'::text, 'return'::text])))` | 1 |
| `statement_lines_number` | check | `CHECK ((line_no >= 1))` | 1 |
| `statement_lines_settlement_once` | partial-unique-index | `CREATE UNIQUE INDEX statement_lines_settlement_once ON rail.statement_lines USING btree (settlement_id) WHERE ((settlement_id IS NOT NULL) AND (NOT copy))` | 2 |
| `statement_lines_keep` | trigger | `after delete or update, runs rail.keep_rows()` | 2 |

### rail.statement_requests

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `statement_requests_range` | check | `CHECK ((((omitted >= 0) AND (omitted <= 50)) AND ((phantom >= 0) AND (phantom <= 50)) AND ((altered >= 0) AND (altered <= 50)) AND ((duplicate >= 0) AND (duplicate <= 50)) AND ((late >= 0) AND (late <= 50))))` | 3 |

### rail.statements

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `statements_closing` | check | `CHECK ((closing_balance = ((opening_balance + credit_sum) - debit_sum)))` | 1 |
| `statements_counts` | check | `CHECK (((credit_count >= 0) AND (debit_count >= 0) AND (credit_sum >= 0) AND (debit_sum >= 0)))` | 1 |
| `statements_date_unique` | unique | `UNIQUE (participant_id, settlement_date)` | 1 |
| `statements_fingerprint` | check | `CHECK ((sha256 = sha256(content)))` | 1 |
| `statements_message_unique` | unique | `UNIQUE (message_id)` | 1 |
| `statements_period` | check | `CHECK ((period_to > period_from))` | 1 |
| `statements_sequence_positive` | check | `CHECK ((sequence >= 1))` | 1 |
| `statements_sequence_unique` | unique | `UNIQUE (participant_id, sequence)` | 1 |
| `statements_follow` | trigger | `after insert, runs rail.check_statement()` | 4 |
| `statements_keep` | trigger | `after delete or update, runs rail.keep_rows()` | 2 |

### rail.transfers

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `transfers_answer_known` | check | `CHECK ((creditor_answer = ANY (ARRAY['ACCP'::text, 'RJCT'::text])))` | 1 |
| `transfers_channel_known` | check | `CHECK ((channel = ANY (ARRAY['key'::text, 'static_qr'::text, 'dynamic_qr'::text])))` | 1 |
| `transfers_deadline` | check | `CHECK (((deadline_at > accepted_at) AND (deadline_at <= (accepted_at + '00:00:20'::interval))))` | 3 |
| `transfers_delivery_message_unique` | unique | `UNIQUE (delivery_message_id)` | 1 |
| `transfers_end_to_end_unique` | unique | `UNIQUE (debtor_participant, end_to_end_id)` | 2 |
| `transfers_reason_known` | check | `CHECK ((reason = ANY (ARRAY['AC03'::text, 'AC04'::text, 'AM02'::text, 'AM03'::text, 'AM05'::text, 'AB05'::text, 'AB06'::text, 'MS03'::text])))` | 1 |
| `transfers_reason_where_rejected` | check | `CHECK (((status = 'rejected'::text) = (reason IS NOT NULL)))` | 2 |
| `transfers_resolution` | check | `CHECK (((status = 'pending'::text) = (resolved_at IS NULL)))` | 1 |
| `transfers_settled_in_time` | check | `CHECK (((status <> 'settled'::text) OR ((resolved_at < deadline_at) AND (creditor_participant IS NOT NULL) AND (currency = 'COP'::text) AND ((amount >= 1) AND (amount <= '999999999999999'::bigint)))))` | 4 |
| `transfers_status_known` | check | `CHECK ((status = ANY (ARRAY['pending'::text, 'settled'::text, 'rejected'::text])))` | 1 |
| `transfers_timeout_after_deadline` | check | `CHECK (((reason <> ALL (ARRAY['AB05'::text, 'AB06'::text])) OR (resolved_at >= deadline_at)))` | 2 |
| `transfers_resolve_once` | trigger | `after delete or update, runs rail.resolve_transfer_once()` | 8 |

## receiver

### receiver.received

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `received_delay_range` | check | `CHECK ((delayed_ms >= 0))` | 1 |
| `received_status_range` | check | `CHECK (((answered_status >= 100) AND (answered_status <= 599)))` | 3 |
| `received_append_only` | trigger | `before delete or update, runs receiver.refuse_change()` | 2 |

### receiver.receivers

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `receivers_faults_range` | check | `CHECK ((((fail_next >= 0) AND (fail_next <= 1000)) AND ((slow_next >= 0) AND (slow_next <= 1000)) AND ((slow_seconds >= 1) AND (slow_seconds <= 120))))` | 5 |
| `receivers_name_format` | check | `CHECK ((name ~ '^[a-z0-9][a-z0-9-]{1,38}[a-z0-9]$'::text))` | 4 |
| `receivers_secret_complete` | check | `CHECK (((secret IS NULL) = (secret_updated_at IS NULL)))` | 1 |
| `receivers_secret_sealed` | check | `CHECK (((secret IS NULL) OR (secret ~ '^v1\.[a-z0-9][a-z0-9-]{0,31}\.[A-Za-z0-9_-]{38,}$'::text)))` | 2 |

## reconciliation

### reconciliation.difference_events

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `difference_events_at_is_id_time` | check | `CHECK ((NOT (at IS DISTINCT FROM uuid_extract_timestamp(id))))` | 2 |
| `difference_events_what_known` | check | `CHECK ((what = ANY (ARRAY['opened'::text, 'proposed'::text, 'approved'::text, 'rejected'::text, 'withdrawn'::text, 'cancelled'::text, 'closed'::text])))` | 1 |
| `difference_events_keep` | trigger | `after delete or update, runs reconciliation.keep_rows()` | 2 |
| `difference_events_no_truncate` | trigger | `before truncate, runs reconciliation.refuse_truncate()` | 1 |

### reconciliation.difference_ledger_lines

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `difference_ledger_lines_line_fk` | foreign-key | `FOREIGN KEY (entry_id, line_no) REFERENCES reconciliation.ledger_lines(entry_id, line_no)` | 1 |
| `difference_ledger_lines_keep` | trigger | `after delete or update, runs reconciliation.keep_rows()` | 2 |
| `difference_ledger_lines_no_truncate` | trigger | `before truncate, runs reconciliation.refuse_truncate()` | 1 |

### reconciliation.differences

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `differences_amount_range` | check | `CHECK (((amount <> 0) AND ((amount >= '-999999999999999'::bigint) AND (amount <= '999999999999999'::bigint))))` | 3 |
| `differences_cause_known` | check | `CHECK ((cause = ANY (ARRAY['rail'::text, 'ledger'::text, 'reversal'::text])))` | 1 |
| `differences_closed` | check | `CHECK ((((status = 'closed'::text) = (closed_at IS NOT NULL)) AND ((status = 'closed'::text) = (closed_how IS NOT NULL))))` | 4 |
| `differences_closed_how_known` | check | `CHECK ((closed_how = ANY (ARRAY['adjusted'::text, 'late'::text, 'reversed'::text])))` | 1 |
| `differences_in_order` | check | `CHECK ((closed_at >= opened_at))` | 1 |
| `differences_late_by` | check | `CHECK (((COALESCE((closed_how = ANY (ARRAY['late'::text, 'reversed'::text])), false) = (late_by_ms IS NOT NULL)) AND (late_by_ms >= 0)))` | 5 |
| `differences_late_cause` | check | `CHECK (((type = 'late'::text) = (cause IS NOT NULL)))` | 2 |
| `differences_line_fk` | foreign-key | `FOREIGN KEY (line_file_id, line_no) REFERENCES reconciliation.file_lines(file_id, line_no)` | 1 |
| `differences_line_whole` | check | `CHECK (((line_file_id IS NULL) = (line_no IS NULL)))` | 2 |
| `differences_opened_at_is_id_time` | check | `CHECK ((NOT (opened_at IS DISTINCT FROM uuid_extract_timestamp(id))))` | 2 |
| `differences_status_known` | check | `CHECK ((status = ANY (ARRAY['open'::text, 'closed'::text])))` | 1 |
| `differences_type_known` | check | `CHECK ((type = ANY (ARRAY['missing_in_ledger'::text, 'missing_in_rail'::text, 'amount_mismatch'::text, 'duplicate'::text, 'late'::text])))` | 1 |
| `differences_undo` | check | `CHECK (((undoes_id IS NULL) OR (type = 'late'::text)))` | 2 |
| `differences_one_open` | partial-unique-index | `CREATE UNIQUE INDEX differences_one_open ON reconciliation.differences USING btree (organization_id, element) WHERE (status = 'open'::text)` | 2 |
| `differences_close_once` | trigger | `after insert or update, runs reconciliation.close_difference_once()` | 4 |
| `differences_keep` | trigger | `after delete or update, runs reconciliation.keep_rows()` | 2 |
| `differences_no_truncate` | trigger | `before truncate, runs reconciliation.refuse_truncate()` | 1 |

### reconciliation.element_file_lines

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `element_file_lines_element_format` | check | `CHECK ((element ~ '^(ref:(credit\|debit):.+\|dup:[0-9a-f-]{36}:[0-9]+)$'::text))` | 3 |
| `element_file_lines_line_fk` | foreign-key | `FOREIGN KEY (file_id, line_no) REFERENCES reconciliation.file_lines(file_id, line_no)` | 1 |
| `element_file_lines_role_element` | check | `CHECK (((role = 'duplicate'::text) = (element ~~ 'dup:%'::text)))` | 1 |
| `element_file_lines_role_known` | check | `CHECK ((role = ANY (ARRAY['primary'::text, 'duplicate'::text])))` | 1 |
| `element_file_lines_one_primary` | partial-unique-index | `CREATE UNIQUE INDEX element_file_lines_one_primary ON reconciliation.element_file_lines USING btree (organization_id, element) WHERE (role = 'primary'::text)` | 1 |
| `element_file_lines_keep` | trigger | `after delete or update, runs reconciliation.keep_rows()` | 2 |
| `element_file_lines_no_truncate` | trigger | `before truncate, runs reconciliation.refuse_truncate()` | 1 |

### reconciliation.element_lines

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `element_lines_element_format` | check | `CHECK ((element ~ '^(ref:(credit\|debit):.+\|line:[0-9a-f-]{36}:[0-9]+)$'::text))` | 3 |
| `element_lines_line_fk` | foreign-key | `FOREIGN KEY (entry_id, line_no) REFERENCES reconciliation.ledger_lines(entry_id, line_no)` | 1 |
| `element_lines_keep` | trigger | `after delete or update, runs reconciliation.keep_rows()` | 2 |
| `element_lines_no_truncate` | trigger | `before truncate, runs reconciliation.refuse_truncate()` | 1 |

### reconciliation.file_lines

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `file_lines_amount_range` | check | `CHECK (((amount >= 1) AND (amount <= '999999999999999'::bigint)))` | 3 |
| `file_lines_direction_known` | check | `CHECK ((direction = ANY (ARRAY['credit'::text, 'debit'::text])))` | 1 |
| `file_lines_kind_known` | check | `CHECK ((kind = ANY (ARRAY['transfer'::text, 'return'::text])))` | 1 |
| `file_lines_number` | check | `CHECK ((line_no >= 1))` | 1 |
| `file_lines_keep` | trigger | `after delete or update, runs reconciliation.keep_rows()` | 2 |
| `file_lines_no_truncate` | trigger | `before truncate, runs reconciliation.refuse_truncate()` | 1 |

### reconciliation.files

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `files_fingerprint` | check | `CHECK ((sha256 = sha256(content)))` | 1 |
| `files_message_unique` | unique | `UNIQUE (organization_id, message_id)` | 1 |
| `files_readable` | check | `CHECK (((status = 'rejected'::text) OR COALESCE(((sequence >= 1) AND (settlement_date IS NOT NULL) AND (period_to > period_from) AND (currency = 'COP'::text) AND (line_count = (credit_count + debit_count)) AND (closing_balance = ((opening_balance + credit_sum) - debit_sum))), false)))` | 8 |
| `files_received_at_is_id_time` | check | `CHECK ((NOT (received_at IS DISTINCT FROM uuid_extract_timestamp(id))))` | 2 |
| `files_reconciled` | check | `CHECK ((num_nulls(reconciled_at, ledger_balance, in_transit, open_amount, unexplained, matched_lines, differences) = CASE WHEN (status = 'reconciled'::text) THEN 0 ELSE 7 END))` | 3 |
| `files_rejection` | check | `CHECK (((status = 'rejected'::text) = (rejection_reason IS NOT NULL)))` | 2 |
| `files_status_known` | check | `CHECK ((status = ANY (ARRAY['waiting_previous'::text, 'validated'::text, 'rejected'::text, 'reconciled'::text])))` | 1 |
| `files_validated` | check | `CHECK (((status = ANY (ARRAY['validated'::text, 'reconciled'::text])) = (validated_at IS NOT NULL)))` | 1 |
| `files_sequence_once` | partial-unique-index | `CREATE UNIQUE INDEX files_sequence_once ON reconciliation.files USING btree (organization_id, sequence) WHERE (status <> 'rejected'::text)` | 2 |
| `files_keep` | trigger | `after delete or update, runs reconciliation.keep_rows()` | 2 |
| `files_move_once` | trigger | `after update, runs reconciliation.move_file_once()` | 5 |
| `files_no_truncate` | trigger | `before truncate, runs reconciliation.refuse_truncate()` | 1 |
| `files_set_once` | trigger | `after update, runs reconciliation.keep_set_once()` | 2 |

### reconciliation.ledger_lines

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `ledger_lines_amount_range` | check | `CHECK (((amount >= 1) AND (amount <= '999999999999999'::bigint)))` | 2 |
| `ledger_lines_origin_complete` | check | `CHECK (((origin_type IS NULL) = (origin_id IS NULL)))` | 2 |
| `ledger_lines_side_known` | check | `CHECK ((side = ANY (ARRAY['debit'::text, 'credit'::text])))` | 1 |
| `ledger_lines_keep` | trigger | `after delete or update, runs reconciliation.keep_rows()` | 2 |
| `ledger_lines_no_truncate` | trigger | `before truncate, runs reconciliation.refuse_truncate()` | 1 |

### reconciliation.participants

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `participants_last_sequence` | check | `CHECK ((last_sequence >= 0))` | 2 |
| `participants_participant_format` | check | `CHECK ((participant_id ~ '^[0-9]{6}$'::text))` | 2 |
| `participants_participant_unique` | unique | `UNIQUE (participant_id)` | 1 |
| `participants_keep` | trigger | `after delete or update, runs reconciliation.keep_rows()` | 2 |
| `participants_no_truncate` | trigger | `before truncate, runs reconciliation.refuse_truncate()` | 1 |

### reconciliation.receipts

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `receipts_file` | check | `CHECK (((outcome = ANY (ARRAY['stored'::text, 'repeated'::text])) = (file_id IS NOT NULL)))` | 3 |
| `receipts_outcome_known` | check | `CHECK ((outcome = ANY (ARRAY['stored'::text, 'repeated'::text, 'conflict'::text])))` | 1 |
| `receipts_sequence_unique` | unique | `UNIQUE (organization_id, mailbox_sequence)` | 1 |
| `receipts_keep` | trigger | `after delete or update, runs reconciliation.keep_rows()` | 2 |
| `receipts_no_truncate` | trigger | `before truncate, runs reconciliation.refuse_truncate()` | 1 |

### reconciliation.resolutions

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `resolutions_accounts` | check | `CHECK ((debit_account <> credit_account))` | 1 |
| `resolutions_amount` | check | `CHECK ((((amount >= 1) AND (amount <= '999999999999999'::bigint)) AND (abs(effect) = amount)))` | 3 |
| `resolutions_cancel_reason_known` | check | `CHECK ((cancel_reason = ANY (ARRAY['late'::text, 'reversed'::text])))` | 1 |
| `resolutions_cancelled_by_system` | check | `CHECK ((((status = 'cancelled'::text) = (cancel_reason IS NOT NULL)) AND ((status <> 'cancelled'::text) OR (NOT (decided_by IS DISTINCT FROM '00000000-0000-0000-0000-000000000000'::uuid)))))` | 3 |
| `resolutions_decided` | check | `CHECK ((((status = 'pending'::text) = (decided_at IS NULL)) AND ((status = 'pending'::text) = (decided_by IS NULL))))` | 5 |
| `resolutions_decision_note` | check | `CHECK (((decision_note IS NULL) OR (((char_length(decision_note) >= 1) AND (char_length(decision_note) <= 500)) AND (decision_note = btrim(decision_note)))))` | 4 |
| `resolutions_entry` | check | `CHECK ((((status = 'approved'::text) = (entry_id IS NOT NULL)) AND ((status = 'approved'::text) = (entry_recorded_at IS NOT NULL))))` | 3 |
| `resolutions_entry_fk` | foreign-key | `FOREIGN KEY (entry_id, organization_id, entry_origin_type, id) REFERENCES entries(id, organization_id, origin_type, origin_id)` | 2 |
| `resolutions_entry_unique` | unique | `UNIQUE (entry_id)` | 1 |
| `resolutions_in_order` | check | `CHECK ((decided_at >= proposed_at))` | 1 |
| `resolutions_proposal_note` | check | `CHECK ((((char_length(proposal_note) >= 1) AND (char_length(proposal_note) <= 500)) AND (proposal_note = btrim(proposal_note))))` | 4 |
| `resolutions_proposed_at_is_id_time` | check | `CHECK ((NOT (proposed_at IS DISTINCT FROM uuid_extract_timestamp(id))))` | 2 |
| `resolutions_rejection_note` | check | `CHECK (((status <> 'rejected'::text) OR (decision_note IS NOT NULL)))` | 1 |
| `resolutions_status_known` | check | `CHECK ((status = ANY (ARRAY['pending'::text, 'approved'::text, 'rejected'::text, 'withdrawn'::text, 'cancelled'::text])))` | 1 |
| `resolutions_two_people` | check | `CHECK (((status <> ALL (ARRAY['approved'::text, 'rejected'::text])) OR COALESCE((decided_by <> proposed_by), false)))` | 3 |
| `resolutions_withdrawn_by_proposer` | check | `CHECK (((status <> 'withdrawn'::text) OR (NOT (decided_by IS DISTINCT FROM proposed_by))))` | 2 |
| `resolutions_one_approved` | partial-unique-index | `CREATE UNIQUE INDEX resolutions_one_approved ON reconciliation.resolutions USING btree (difference_id) WHERE (status = 'approved'::text)` | 1 |
| `resolutions_one_pending` | partial-unique-index | `CREATE UNIQUE INDEX resolutions_one_pending ON reconciliation.resolutions USING btree (difference_id) WHERE (status = 'pending'::text)` | 1 |
| `resolutions_decide_once` | trigger | `after insert or update, runs reconciliation.decide_resolution_once()` | 4 |
| `resolutions_keep` | trigger | `after delete or update, runs reconciliation.keep_rows()` | 2 |
| `resolutions_no_truncate` | trigger | `before truncate, runs reconciliation.refuse_truncate()` | 1 |

## webhooks

### webhooks.attempts

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `attempts_duration_range` | check | `CHECK ((duration_ms >= 0))` | 2 |
| `attempts_number_range` | check | `CHECK ((number >= 1))` | 1 |
| `attempts_outcome_known` | check | `CHECK ((outcome = ANY (ARRAY['delivered'::text, 'http_error'::text, 'timeout'::text, 'connection_error'::text])))` | 1 |
| `attempts_status_range` | check | `CHECK (((status_code >= 100) AND (status_code <= 599)))` | 3 |
| `attempts_status_where_answered` | check | `CHECK (((status_code IS NOT NULL) = (outcome = ANY (ARRAY['delivered'::text, 'http_error'::text]))))` | 3 |
| `attempts_append_only` | trigger | `before delete or update, runs webhooks.refuse_change()` | 2 |

### webhooks.deliveries

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `deliveries_attempts_range` | check | `CHECK ((attempts >= 0))` | 1 |
| `deliveries_created_at_is_id_time` | check | `CHECK ((NOT (created_at IS DISTINCT FROM uuid_extract_timestamp(id))))` | 2 |
| `deliveries_delivered_at` | check | `CHECK (((status <> 'delivered'::text) OR (delivered_at IS NOT NULL)))` | 1 |
| `deliveries_endpoint_fk` | foreign-key | `FOREIGN KEY (organization_id, endpoint_id) REFERENCES webhooks.endpoints(organization_id, id)` | 2 |
| `deliveries_failed_at` | check | `CHECK (((status <> 'failed'::text) OR (failed_at IS NOT NULL)))` | 1 |
| `deliveries_once` | unique | `UNIQUE (endpoint_id, event_id)` | 1 |
| `deliveries_pending_scheduled` | check | `CHECK (((status = 'pending'::text) = (next_attempt_at IS NOT NULL)))` | 3 |
| `deliveries_resend_complete` | check | `CHECK (((resend_requested_at IS NULL) = (resend_requested_by IS NULL)))` | 1 |
| `deliveries_status_known` | check | `CHECK ((status = ANY (ARRAY['pending'::text, 'delivered'::text, 'failed'::text])))` | 1 |

### webhooks.endpoints

| Guarantee | Kind | What it says | Cases |
| --- | --- | --- | --- |
| `endpoints_created_at_is_id_time` | check | `CHECK ((NOT (created_at IS DISTINCT FROM uuid_extract_timestamp(id))))` | 2 |
| `endpoints_description_length` | check | `CHECK ((((char_length(description) >= 1) AND (char_length(description) <= 200)) AND (description = btrim(description))))` | 4 |
| `endpoints_disabled_reason` | check | `CHECK ((((status = 'disabled'::text) = (disabled_reason IS NOT NULL)) AND (disabled_reason = ANY (ARRAY['by_member'::text, 'consecutive_failures'::text]))))` | 4 |
| `endpoints_event_types_count` | check | `CHECK (((cardinality(event_types) >= 1) AND (cardinality(event_types) <= 50)))` | 4 |
| `endpoints_failures_range` | check | `CHECK ((consecutive_failures >= 0))` | 1 |
| `endpoints_organization_key` | unique | `UNIQUE (organization_id, id)` | 1 |
| `endpoints_secret_sealed` | check | `CHECK ((secret ~ '^v1\.[a-z0-9][a-z0-9-]{0,31}\.[A-Za-z0-9_-]{38,}$'::text))` | 3 |
| `endpoints_status_known` | check | `CHECK ((status = ANY (ARRAY['active'::text, 'paused'::text, 'disabled'::text])))` | 1 |
| `endpoints_url_format` | check | `CHECK (((url ~ '^https?://[^\s/?#]+[^\s]*$'::text) AND (char_length(url) <= 2000)))` | 4 |
