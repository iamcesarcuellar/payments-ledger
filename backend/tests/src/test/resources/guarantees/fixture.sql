-- The rows the scenario cannot leave through the ledger's API in the tests (ADR 128), written in the test database only:
-- the simulator's own schemas (rail, bank and receiver; the simulator does not run in the tests), and three tables of the
-- platform that only the worker's Kafka side writes (the relay's last sent position, the consumers' lag) or that only a
-- failing invariant writes. Every row meets every rule of its table: the cases copy them with one change. Synthetic data.

-- The rail: a participant of a ledger with its signing key (sealed, as the simulator keeps it), its keys, a transfer
-- settled and one rejected, a return, the positions, the settlements of a day, its file (statement) with its lines, the
-- differences the simulator put, the mailbox and the close.
INSERT INTO rail.participants (id, kind, name, reference, delivery_url, signing_key)
VALUES ('800001', 'ledger', 'Fixture ledger participant (synthetic)', 'fixture-organization', 'http://127.0.0.1:9/rail/v1',
        ${participantKey});

INSERT INTO rail.directory_keys (id, key_type, key_value, participant_id, account_reference, holder_name, merchant, status,
    registered_at, cancelled_at)
VALUES ('019b0000-0000-7000-8000-000000000001', 'mobile', '3999990001', '800001', 'ACC-FIXTURE-1', 'Fixture holder', false,
        'active', now(), NULL),
       ('019b0000-0000-7000-8000-000000000002', 'merchant_code', '9000000001', '800001', 'ACC-FIXTURE-2', 'Fixture merchant',
        true, 'cancelled', now(), now());

INSERT INTO rail.transfers (id, debtor_participant, creditor_participant, end_to_end_id, order_message_id,
    delivery_message_id, fingerprint, amount, currency, key_type, key_value, creditor_account, creditor_name, debtor_name,
    debtor_account, reference, channel, status, reason, faults, creditor_answer, accepted_at, deadline_at, delivered_at,
    answered_at, resolved_at, notified_at)
VALUES ('019b0000-0000-7000-8000-000000000011', '900001', '800001', 'E2EFIXTURE0001', 'ORDFIXTURE0001', 'DLVFIXTURE0001',
        sha256('fixture transfer one'), 150000, 'COP', 'mobile', '3999990001', 'ACC-FIXTURE-1', 'Fixture holder',
        'Synthetic payer', '0000000000000000000001', NULL, 'key', 'settled', NULL, '{}', 'ACCP',
        now() - interval '10 seconds', now() + interval '9 seconds', now() - interval '9 seconds',
        now() - interval '8 seconds', now() - interval '7 seconds', now() - interval '6 seconds'),
       ('019b0000-0000-7000-8000-000000000012', '900001', '800001', 'E2EFIXTURE0002', 'ORDFIXTURE0002', 'DLVFIXTURE0002',
        sha256('fixture transfer two'), 25000, 'COP', 'mobile', '3999990001', 'ACC-FIXTURE-1', 'Fixture holder',
        'Synthetic payer', '0000000000000000000001', 'INV-7', 'key', 'rejected', 'AC04', '{}', 'RJCT',
        now() - interval '10 seconds', now() + interval '9 seconds', now() - interval '9 seconds',
        now() - interval '8 seconds', now() - interval '8 seconds', NULL);

INSERT INTO rail.returns (id, transfer_id, participant_id, message_id, return_id, original_tx_id, fingerprint, amount,
    currency, reason, status, rejection_reason, faults, received_at)
VALUES ('019b0000-0000-7000-8000-000000000021', '019b0000-0000-7000-8000-000000000011', '800001', 'RTNMSGFIXTURE1',
        'RTNFIXTURE1', '019b0000-0000-7000-8000-000000000011', sha256('fixture return'), 50000, 'COP', 'MD06', 'settled',
        NULL, '{}', now()),
       ('019b0000-0000-7000-8000-000000000022', '019b0000-0000-7000-8000-000000000011', '800001', 'RTNMSGFIXTURE2',
        'RTNFIXTURE2', '019b0000-0000-7000-8000-000000000011', sha256('fixture return refused'), 900000, 'COP', 'MD06',
        'rejected', 'AM02', '{}', now());

INSERT INTO rail.positions (participant_id, currency, received, sent, updated_at)
VALUES ('800001', 'COP', 150000, 50000, now());

INSERT INTO rail.settlements (id, participant_id, kind, transfer_id, return_id, direction, amount, currency, reference,
    end_to_end_id, original_transaction_id, settlement_date, settled_at)
VALUES ('019b0000-0000-7000-8000-000000000031', '800001', 'transfer', '019b0000-0000-7000-8000-000000000011', NULL, 'credit',
        150000, 'COP', '019b0000-0000-7000-8000-000000000011', 'E2EFIXTURE0001', NULL, DATE '2026-11-26',
        now() - interval '7 seconds'),
       ('019b0000-0000-7000-8000-000000000032', '800001', 'return', '019b0000-0000-7000-8000-000000000011',
        '019b0000-0000-7000-8000-000000000021', 'debit', 50000, 'COP', 'RTNFIXTURE1', NULL,
        '019b0000-0000-7000-8000-000000000011', DATE '2026-11-26', now());

INSERT INTO rail.statements (id, participant_id, sequence, settlement_date, message_id, period_from, period_to,
    opening_balance, closing_balance, credit_count, credit_sum, debit_count, debit_sum, content, sha256, created_at)
VALUES ('019b0000-0000-7000-8000-000000000041', '800001', 1, DATE '2026-11-26', 'STMTFIXTURE0001',
        now() - interval '1 day', now(), 0, 100000, 1, 150000, 1, 50000, convert_to('<Document/>', 'UTF8'),
        sha256(convert_to('<Document/>', 'UTF8')), now());

INSERT INTO rail.statement_lines (statement_id, line_no, settlement_id, copy, kind, direction, amount, reference,
    end_to_end_id, original_transaction_id, settlement_date, settled_at)
VALUES ('019b0000-0000-7000-8000-000000000041', 1, '019b0000-0000-7000-8000-000000000031', false, 'transfer', 'credit',
        150000, '019b0000-0000-7000-8000-000000000011', 'E2EFIXTURE0001', NULL, DATE '2026-11-26', now()),
       ('019b0000-0000-7000-8000-000000000041', 2, '019b0000-0000-7000-8000-000000000032', false, 'return', 'debit', 50000,
        'RTNFIXTURE1', NULL, '019b0000-0000-7000-8000-000000000011', DATE '2026-11-26', now()),
       ('019b0000-0000-7000-8000-000000000041', 3, '019b0000-0000-7000-8000-000000000031', true, 'transfer', 'credit',
        150000, '019b0000-0000-7000-8000-000000000011', 'E2EFIXTURE0001', NULL, DATE '2026-11-26', now());

INSERT INTO rail.statement_requests (participant_id, omitted, phantom, altered, duplicate, late, requested_at)
VALUES ('800001', 1, 0, 0, 1, 0, now());

INSERT INTO rail.statement_differences (id, statement_id, participant_id, kind, applied, reference, settlement_id, direction,
    settled_amount, file_amount, line_no, note, created_at)
VALUES ('019b0000-0000-7000-8000-000000000051', '019b0000-0000-7000-8000-000000000041', '800001', 'duplicate', true,
        '019b0000-0000-7000-8000-000000000011', '019b0000-0000-7000-8000-000000000031', 'credit', 150000, 150000, 3, NULL,
        now()),
       ('019b0000-0000-7000-8000-000000000052', '019b0000-0000-7000-8000-000000000041', '800001', 'omitted', false, NULL,
        NULL, NULL, NULL, NULL, NULL, 'nothing left to omit', now());

INSERT INTO rail.mailbox (participant_id, sequence, statement_id, repeated, published_at)
VALUES ('800001', 1, '019b0000-0000-7000-8000-000000000041', false, now());

INSERT INTO rail.settlement_closes (settlement_date, next_date, closed_at, files, lines, differences, repeated)
VALUES (DATE '2026-11-26', DATE '2026-11-27', now(), 1, 3, 1, false);

-- The bank: the participant's account, a deposit, the batch file it received and the report it published, the batch, its
-- transactions (paid, rejected, and paid then returned), and a day close.
INSERT INTO bank.accounts (participant_id, account_number, currency, balance, last_sequence, opened_at, updated_at)
VALUES ('800001', '8000010001', 'COP', 1000000, 1, now(), now());

INSERT INTO bank.deposits (id, participant_id, reference, amount, business_date, deposited_at)
VALUES ('019b0000-0000-7000-8000-000000000061', '800001', 'DEP-FIXTURE-1', 1300000, DATE '2026-11-26', now());

INSERT INTO bank.files (id, participant_id, direction, file_type, message_id, sha256, content, business_date, created_at,
    batch_id, sequence, published_at, publish_on, withheld, faults)
VALUES ('019b0000-0000-7000-8000-000000000071', '800001', 'received', 'pain.001.001.09', 'BATCHFIXTURE0001',
        sha256(convert_to('<Batch/>', 'UTF8')), convert_to('<Batch/>', 'UTF8'), DATE '2026-11-26', now(), NULL, NULL, NULL,
        NULL, false, '{}'),
       ('019b0000-0000-7000-8000-000000000072', '800001', 'published', 'pain.002.001.10', 'REPORTFIXTURE0001',
        sha256(convert_to('<Report/>', 'UTF8')), convert_to('<Report/>', 'UTF8'), DATE '2026-11-26', now(),
        '019b0000-0000-7000-8000-000000000081', 1, now(), NULL, false, '{}');

INSERT INTO bank.batches (id, participant_id, file_id, message_id, payment_info_id, business_date, received_at,
    transaction_count, control_sum, status, processed_on, processed_at)
VALUES ('019b0000-0000-7000-8000-000000000081', '800001', '019b0000-0000-7000-8000-000000000071', 'BATCHFIXTURE0001',
        'PMTINF1', DATE '2026-11-26', now(), 3, 300000, 'processed', DATE '2026-11-26', now());

INSERT INTO bank.transactions (id, batch_id, participant_id, position, instruction_id, end_to_end_id, amount, currency,
    creditor_bank, account_type, account_number, creditor_name, creditor_id, status)
VALUES ('019b0000-0000-7000-8000-000000000091', '019b0000-0000-7000-8000-000000000081', '800001', 1, 'INSTR1', 'E2EBANK1',
        100000, 'COP', '9001', 'savings', '1234567890', 'Fixture holder', 'CC 9990000123', 'pending'),
       ('019b0000-0000-7000-8000-000000000092', '019b0000-0000-7000-8000-000000000081', '800001', 2, 'INSTR2', 'E2EBANK2',
        100000, 'COP', '9002', 'checking', '1234560001', 'Fixture holder', 'CC 9990000123', 'pending'),
       ('019b0000-0000-7000-8000-000000000093', '019b0000-0000-7000-8000-000000000081', '800001', 3, 'INSTR3', 'E2EBANK3',
        100000, 'COP', '9003', 'savings', '1234560090', 'Fixture holder', 'CC 9990000123', 'pending');
UPDATE bank.transactions SET status = 'paid', decided_on = DATE '2026-11-26'
WHERE id = '019b0000-0000-7000-8000-000000000091';
UPDATE bank.transactions SET status = 'rejected', reason = 'AC01', decided_on = DATE '2026-11-26'
WHERE id = '019b0000-0000-7000-8000-000000000092';
UPDATE bank.transactions SET status = 'paid', decided_on = DATE '2026-11-26', return_due_on = DATE '2026-11-27',
    return_reason = 'AC04' WHERE id = '019b0000-0000-7000-8000-000000000093';
UPDATE bank.transactions SET status = 'returned', returned_on = DATE '2026-11-27'
WHERE id = '019b0000-0000-7000-8000-000000000093';

INSERT INTO bank.day_closes (business_date, next_date, closed_at, batches, paid, rejected, returned, published)
VALUES (DATE '2026-11-26', DATE '2026-11-27', now(), 1, 2, 1, 1, 2);

-- The simulator's receiver of webhooks, with its secret sealed: a receiver and one delivery it received.
INSERT INTO receiver.receivers (name, secret, secret_updated_at, fail_next, slow_next, slow_seconds, created_at)
VALUES ('fixture-receiver', ${receiverSecret}, now(), 0, 0, 10, now());

INSERT INTO receiver.received (id, receiver, event_id, event_type, timestamp_value, signature, signature_valid,
    answered_status, delayed_ms, body, received_at)
VALUES ('019b0000-0000-7000-8000-0000000000a1', 'fixture-receiver', '019b0000-0000-7000-8000-0000000000a2',
        'payment.completed', '1764000000', 'v1=fixture', true, 200, 0, '{"synthetic":true}', now());

-- The platform: the relay's last sent position of a lane, a consumer's lag, and a failure of an invariant that recovered.
INSERT INTO common.outbox_sent (lane, last_position, sent_at) VALUES (0, 1, now()) ON CONFLICT (lane) DO NOTHING;

INSERT INTO common.consumer_lag (consumer, topic, topic_partition, committed_offset, end_offset, measured_at)
VALUES ('movements-projection', 'ledger.movements.v1', 0, 10, 10, now()) ON CONFLICT DO NOTHING;

INSERT INTO common.invariant_failures (id, organization_id, invariant, failing_since, last_seen_at, recovered_at,
    first_figures, last_figures, examples, evaluations)
SELECT id, ${org}, 'entries-balance', uuid_extract_timestamp(id), uuid_extract_timestamp(id),
       uuid_extract_timestamp(id) + interval '1 second', '{}', '{}', '[]', 1
FROM (SELECT uuidv7() AS id) fresh;
