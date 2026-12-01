package com.iamcesarcuellar.ledger.tests.guarantees;

import java.util.List;

/** The guarantees of the common schema: idempotency keys, the outbox and the inbox, lags, invariants and jobs. */
final class CommonCases {

    private static final String CONSUMER = "consumer = 'movements-projection'";
    private static final String COVERAGE = "topic = 'ledger.holds.v1'";
    private static final String KEY = "scope_kind = 'organization' AND scope_id = ${org}";
    private static final String ORG = "organization_id = ${org}";
    private static final String RECOVERED = "organization_id = ${org} AND recovered_at IS NOT NULL";
    private static final String OPEN = "organization_id = ${org} AND recovered_at IS NULL";
    private static final String RESULT = "organization_id = ${org} AND invariant = 'entries-balance'";
    private static final String JOB = "job = 'sealing'";
    private static final String PUBLISHED = "organization_id = ${org} AND published_at IS NOT NULL";
    private static final String NEW_ID = "pg_temp.id_like(id)";
    private static final String TWENTY_ONE = "(SELECT jsonb_agg(n) FROM generate_series(1, 21) n)";
    /** An event of version 7 that no row has. */
    private static final String UNPUBLISHED = "'019b0000-0000-7000-8000-0000000e0001'";

    private static final String UNPUBLISHED_EVENT = "event_id = " + UNPUBLISHED;
    /** The event a stopped lane names. */
    private static final String LANE_EVENT = "'019b0000-0000-7000-8000-0000000e0002'";
    /** An identifier of version 4, which carries no instant. */
    private static final String VERSION_4 = "'6f1c2a3b-4d5e-4f60-8a7b-9c0d1e2f3a4b'";
    /** An identifier whose version digit says 7 but whose variant is not RFC 9562's, so it has no version. */
    private static final String OTHER_VARIANT = "'019b0000-0000-7000-0000-000000000001'";

    private CommonCases() {}

    static List<Case> cases() {
        return List.of(
                Case.violates("common.consumer_lag.consumer_lag_offsets", "a committed offset below zero")
                        .update("common.consumer_lag", CONSUMER, "committed_offset = -1"),
                Case.violates("common.consumer_lag.consumer_lag_offsets", "an end offset below zero")
                        .update("common.consumer_lag", CONSUMER, "end_offset = -1"),
                Case.violates("common.event_coverage.event_coverage_topic_format", "a topic in capitals")
                        .copy("common.event_coverage", COVERAGE, "topic", "'Ledger.Holds.v1'"),
                Case.violates("common.event_coverage.event_coverage_topic_format", "a topic with no version")
                        .copy("common.event_coverage", COVERAGE, "topic", "'ledger.holds'"),
                Case.violates("common.event_coverage.event_coverage_insert_only", "a coverage moved")
                        .update("common.event_coverage", COVERAGE, "since = since - interval '1 day'")
                        .state("23001"),
                Case.violates("common.event_coverage.event_coverage_insert_only", "a coverage deleted")
                        .delete("common.event_coverage", COVERAGE)
                        .state("23001"),
                Case.violates("common.event_coverage.event_coverage_no_truncate", "the coverage truncated")
                        .truncate("common.event_coverage")
                        .state("23001")
                        .saying("common.event_coverage is never truncated"),
                Case.violates("common.idempotency_keys.idempotency_keys_expire_after_creation", "expiring when made")
                        .update("common.idempotency_keys", KEY, "expires_at = created_at"),
                Case.violates("common.idempotency_keys.idempotency_keys_fingerprint_sha256", "a hash of one byte")
                        .update("common.idempotency_keys", KEY, "fingerprint = '\\x01'::bytea"),
                Case.violates("common.idempotency_keys.idempotency_keys_key_format", "a key of seven characters")
                        .update("common.idempotency_keys", KEY, "idempotency_key = 'abcdefg'"),
                Case.violates("common.idempotency_keys.idempotency_keys_key_format", "a key with spaces")
                        .update("common.idempotency_keys", KEY, "idempotency_key = 'test key 0001'"),
                Case.violates("common.idempotency_keys.idempotency_keys_completed", "a key committed with no answer")
                        .copy(
                                "common.idempotency_keys",
                                KEY,
                                "idempotency_key",
                                "'claimed-' || idempotency_key",
                                "status_code",
                                "NULL",
                                "location",
                                "NULL",
                                "body",
                                "NULL")
                        .deferred(),
                Case.violates("common.idempotency_keys.idempotency_keys_completed", "a key's answer emptied")
                        .update("common.idempotency_keys", KEY, "status_code = NULL")
                        .deferred(),
                Case.accepts("common.idempotency_keys.idempotency_keys_completed", "a key claimed, then answered")
                        .copy(
                                "common.idempotency_keys",
                                KEY,
                                "idempotency_key",
                                "'claimed-' || idempotency_key",
                                "status_code",
                                "NULL",
                                "location",
                                "NULL",
                                "body",
                                "NULL")
                        .update("common.idempotency_keys", KEY + " AND status_code IS NULL", "status_code = 201")
                        .deferred(),
                Case.violates("common.idempotency_keys.idempotency_keys_only_successes", "a conflict kept")
                        .update("common.idempotency_keys", KEY, "status_code = 409"),
                Case.violates("common.idempotency_keys.idempotency_keys_only_successes", "a redirect kept")
                        .update("common.idempotency_keys", KEY, "status_code = 302"),
                Case.violates("common.idempotency_keys.idempotency_keys_scope_kind_known", "an unknown kind of scope")
                        .update("common.idempotency_keys", KEY, "scope_kind = 'team'"),
                Case.violates("common.inbox.inbox_consumer_format", "a consumer in capitals")
                        .update("common.inbox", CONSUMER, "consumer = 'Movements-Projection'"),
                Case.violates("common.inbox.inbox_consumer_format", "a consumer with an underscore")
                        .update("common.inbox", CONSUMER, "consumer = 'movements_projection'"),
                Case.violates("common.invariant_evaluations.invariant_evaluations_last", "a start with no end")
                        .update("common.invariant_evaluations", ORG, "finished_at = NULL"),
                Case.violates("common.invariant_evaluations.invariant_evaluations_last", "an end before the start")
                        .update("common.invariant_evaluations", ORG, "finished_at = started_at - interval '1 second'"),
                Case.violates("common.invariant_evaluations.invariant_evaluations_last", "an end on no one's request")
                        .update("common.invariant_evaluations", ORG, "trigger = NULL"),
                Case.violates("common.invariant_evaluations.invariant_evaluations_position", "a position below zero")
                        .update("common.invariant_evaluations", ORG, "activity_position = -1"),
                Case.violates("common.invariant_evaluations.invariant_evaluations_running", "a run with no trigger")
                        .update("common.invariant_evaluations", ORG, "running_since = now()"),
                Case.violates("common.invariant_evaluations.invariant_evaluations_trigger_known", "an unknown trigger")
                        .update("common.invariant_evaluations", ORG, "trigger = 'cron'"),
                Case.violates("common.invariant_evaluations.invariant_evaluations_trigger_known", "running on cron")
                        .update("common.invariant_evaluations", ORG, "running_since = now(), running_trigger = 'cron'"),
                Case.violates("common.invariant_failures.invariant_failures_evaluations", "no evaluation")
                        .update("common.invariant_failures", RECOVERED, "evaluations = 0"),
                Case.violates("common.invariant_failures.invariant_failures_examples", "twenty-one examples")
                        .update("common.invariant_failures", RECOVERED, "examples = " + TWENTY_ONE),
                Case.violates("common.invariant_failures.invariant_failures_figures", "figures in an array")
                        .update("common.invariant_failures", RECOVERED, "first_figures = '[]'"),
                Case.violates("common.invariant_failures.invariant_failures_in_order", "last seen before it began")
                        .update(
                                "common.invariant_failures",
                                RECOVERED,
                                "last_seen_at = failing_since - interval '1 second'"),
                Case.violates("common.invariant_failures.invariant_failures_in_order", "recovered before last seen")
                        .update(
                                "common.invariant_failures",
                                RECOVERED,
                                "recovered_at = last_seen_at - interval '1 second'"),
                Case.violates("common.invariant_failures.invariant_failures_invariant_format", "a rule in capitals")
                        .update("common.invariant_failures", RECOVERED, "invariant = 'Entries-Balance'"),
                Case.violates("common.invariant_failures.invariant_failures_since_is_id_time", "a start moved")
                        .update(
                                "common.invariant_failures",
                                RECOVERED,
                                "failing_since = failing_since - interval '1 second'"),
                Case.violates("common.invariant_failures.invariant_failures_since_is_id_time", "a version 4 identifier")
                        .copy("common.invariant_failures", RECOVERED, "id", VERSION_4),
                Case.violates("common.invariant_failures.invariant_failures_one_open", "two open failures of one rule")
                        .copy("common.invariant_failures", RECOVERED, "id", NEW_ID, "recovered_at", "NULL")
                        .copy("common.invariant_failures", RECOVERED, "id", NEW_ID, "recovered_at", "NULL"),
                Case.accepts("common.invariant_failures.invariant_failures_one_open", "open again after a recovery")
                        .copy("common.invariant_failures", RECOVERED, "id", NEW_ID, "recovered_at", "NULL"),
                Case.violates("common.invariant_failures.invariant_failures_kept", "a failure deleted")
                        .delete("common.invariant_failures", RECOVERED)
                        .state("23001"),
                Case.violates("common.invariant_failures.invariant_failures_kept", "a recovered failure changed")
                        .update("common.invariant_failures", RECOVERED, "last_figures = '{\"entries\": 1}'")
                        .state("23001"),
                Case.violates("common.invariant_failures.invariant_failures_kept", "an open failure's first figures")
                        .copy("common.invariant_failures", RECOVERED, "id", NEW_ID, "recovered_at", "NULL")
                        .update("common.invariant_failures", OPEN, "first_figures = '{\"entries\": 1}'")
                        .state("23001"),
                Case.violates("common.invariant_failures.invariant_failures_kept", "an open failure seen earlier")
                        .copy(
                                "common.invariant_failures",
                                RECOVERED,
                                "id",
                                NEW_ID,
                                "recovered_at",
                                "NULL",
                                "last_seen_at",
                                "last_seen_at + interval '1 hour'")
                        .update("common.invariant_failures", OPEN, "last_seen_at = last_seen_at - interval '1 minute'")
                        .state("23001"),
                Case.violates("common.invariant_failures.invariant_failures_kept", "an open failure counted down")
                        .copy(
                                "common.invariant_failures",
                                RECOVERED,
                                "id",
                                NEW_ID,
                                "recovered_at",
                                "NULL",
                                "evaluations",
                                "5")
                        .update("common.invariant_failures", OPEN, "evaluations = 4")
                        .state("23001"),
                Case.accepts("common.invariant_failures.invariant_failures_kept", "seen again, then recovered")
                        .copy("common.invariant_failures", RECOVERED, "id", NEW_ID, "recovered_at", "NULL")
                        .update(
                                "common.invariant_failures",
                                OPEN,
                                "evaluations = evaluations + 1, "
                                        + "last_seen_at = last_seen_at + interval '1 minute', "
                                        + "last_figures = '{\"entries\": 2}', "
                                        + "recovered_at = last_seen_at + interval '2 minutes'"),
                Case.violates("common.invariant_failures.invariant_failures_no_truncate", "the failures truncated")
                        .truncate("common.invariant_failures")
                        .state("23001")
                        .saying("common.invariant_failures is never truncated"),
                Case.violates("common.invariant_results.invariant_results_examples", "examples of a rule that holds")
                        .update("common.invariant_results", RESULT, "examples = '[\"synthetic\"]'"),
                Case.violates("common.invariant_results.invariant_results_examples", "a failure's 21 examples")
                        .update("common.invariant_results", RESULT, "status = 'fails', examples = " + TWENTY_ONE),
                Case.violates("common.invariant_results.invariant_results_figures", "figures in an array")
                        .update("common.invariant_results", RESULT, "figures = '[]'"),
                Case.violates("common.invariant_results.invariant_results_invariant_format", "a rule with spaces")
                        .update("common.invariant_results", RESULT, "invariant = 'entries balance'"),
                Case.violates("common.invariant_results.invariant_results_note_format", "a note in capitals")
                        .update("common.invariant_results", RESULT, "note = 'Partial_Check'"),
                Case.violates("common.invariant_results.invariant_results_reason", "not evaluable for no reason")
                        .update("common.invariant_results", RESULT, "status = 'not_evaluable'"),
                Case.violates("common.invariant_results.invariant_results_reason", "a reason for a rule that holds")
                        .update("common.invariant_results", RESULT, "reason = 'too_early'"),
                Case.violates("common.invariant_results.invariant_results_reason_format", "a reason in capitals")
                        .update("common.invariant_results", RESULT, "status = 'not_evaluable', reason = 'Too Early'"),
                Case.violates("common.invariant_results.invariant_results_status_known", "an unknown status")
                        .update("common.invariant_results", RESULT, "status = 'unknown'"),
                Case.violates("common.invariant_results.invariant_results_trigger_known", "an unknown trigger")
                        .update("common.invariant_results", RESULT, "trigger = 'cron'"),
                Case.violates("common.job_status.job_status_details", "details in an array")
                        .update("common.job_status", JOB, "details = '[]'"),
                Case.violates("common.job_status.job_status_failure", "a failure with no class")
                        .update("common.job_status", JOB, "last_failed_at = now()"),
                Case.violates("common.job_status.job_status_failure", "a class with no failure")
                        .update("common.job_status", JOB, "last_failure = 'java.lang.IllegalStateException'"),
                Case.violates("common.job_status.job_status_failure_format", "a failure that is a message")
                        .update("common.job_status", JOB, "last_failed_at = now(), last_failure = 'Timed out'"),
                Case.violates("common.job_status.job_status_name_format", "a job in capitals")
                        .update("common.job_status", JOB, "job = 'Sealing'"),
                Case.violates("common.job_status.job_status_pending", "a negative backlog")
                        .update("common.job_status", JOB, "pending = -1"),
                Case.violates("common.job_status.job_status_pending", "an oldest pending with nothing pending")
                        .update("common.job_status", JOB, "oldest_pending_at = now()"),
                Case.violates("common.outbox.outbox_event_id_is_v7", "an event identifier of version 4")
                        .update("common.outbox", PUBLISHED, "event_id = gen_random_uuid()"),
                Case.violates("common.outbox.outbox_event_id_is_v7", "an event identifier of another variant")
                        .copy("common.outbox", PUBLISHED, "event_id", OTHER_VARIANT),
                Case.violates("common.outbox.outbox_message_is_an_object", "a message that is an array")
                        .update("common.outbox", PUBLISHED, "message = '[]'"),
                Case.violates("common.outbox.outbox_published_after", "published before it happened")
                        .update("common.outbox", PUBLISHED, "published_at = occurred_at - interval '2 minutes'"),
                Case.violates("common.outbox.outbox_schema_version_range", "schema version 0")
                        .update("common.outbox", PUBLISHED, "schema_version = 0"),
                Case.violates("common.outbox.outbox_schema_version_range", "schema version 1000")
                        .update("common.outbox", PUBLISHED, "schema_version = 1000"),
                Case.accepts("common.outbox.outbox_schema_version_range", "schema versions 1 and 999, as new events")
                        .copy("common.outbox", PUBLISHED, "event_id", "uuidv7()", "schema_version", "1")
                        .copy("common.outbox", PUBLISHED, "event_id", "uuidv7()", "schema_version", "999"),
                Case.violates("common.outbox.outbox_topic_format", "a topic in capitals")
                        .update("common.outbox", PUBLISHED, "topic = 'Ledger.Movements.v1'"),
                Case.violates("common.outbox.outbox_topic_format", "a topic with no version")
                        .update("common.outbox", PUBLISHED, "topic = 'ledger.movements'"),
                Case.violates("common.outbox.outbox_traceparent_format", "a trace context cut short")
                        .update("common.outbox", PUBLISHED, "traceparent = '00-a1a641a35162c46283cc9fd85407b326'"),
                Case.violates("common.outbox.outbox_type_format", "a type in capitals")
                        .update("common.outbox", PUBLISHED, "event_type = 'Movement.Recorded'"),
                Case.violates("common.outbox.outbox_event_unique", "one event twice")
                        .copy("common.outbox", PUBLISHED),
                Case.violates("common.outbox.outbox_insert_only", "an event deleted before it was published")
                        .copy("common.outbox", PUBLISHED, "event_id", UNPUBLISHED, "published_at", "NULL")
                        .delete("common.outbox", UNPUBLISHED_EVENT)
                        .state("23001"),
                Case.violates("common.outbox.outbox_insert_only", "a published mark set again")
                        .update("common.outbox", PUBLISHED, "published_at = published_at + interval '1 second'")
                        .state("23001"),
                Case.violates("common.outbox.outbox_insert_only", "a message changed as it is published")
                        .copy("common.outbox", PUBLISHED, "event_id", UNPUBLISHED, "published_at", "NULL")
                        .update("common.outbox", UNPUBLISHED_EVENT, "published_at = occurred_at, message = '{}'")
                        .state("23001"),
                Case.accepts("common.outbox.outbox_insert_only", "an event published once, then purged")
                        .copy("common.outbox", PUBLISHED, "event_id", UNPUBLISHED, "published_at", "NULL")
                        .update("common.outbox", UNPUBLISHED_EVENT, "published_at = occurred_at")
                        .delete("common.outbox", UNPUBLISHED_EVENT),
                Case.violates("common.outbox.outbox_no_truncate", "the outbox truncated")
                        .truncate("common.outbox")
                        .state("23001")
                        .saying("common.outbox is never truncated"),
                Case.violates("common.outbox_lanes.outbox_lanes_stopped", "a lane stopped by no event")
                        .update("common.outbox_lanes", "lane = 3", "stopped_at = now(), stopped_reason = 'refused'"),
                Case.violates("common.outbox_lanes.outbox_lanes_stopped", "a lane stopped with no reason")
                        .update(
                                "common.outbox_lanes",
                                "lane = 3",
                                "stopped_at = now(), stopped_by_event = " + LANE_EVENT),
                Case.accepts("common.outbox_lanes.outbox_lanes_stopped", "a lane stopped, then cleared")
                        .update(
                                "common.outbox_lanes",
                                "lane = 3",
                                "stopped_at = now(), stopped_by_event = " + LANE_EVENT
                                        + ", stopped_reason = 'RecordTooLargeException: too large'")
                        .update(
                                "common.outbox_lanes",
                                "lane = 3",
                                "stopped_at = NULL, stopped_by_event = NULL, stopped_reason = NULL"),
                Case.violates("common.outbox_lanes.outbox_lanes_stopped_reason_length", "an empty reason")
                        .update(
                                "common.outbox_lanes",
                                "lane = 3",
                                "stopped_at = now(), stopped_by_event = " + LANE_EVENT + ", stopped_reason = ''"),
                Case.violates("common.outbox_lanes.outbox_lanes_stopped_reason_length", "a reason of 501 characters")
                        .update(
                                "common.outbox_lanes",
                                "lane = 3",
                                "stopped_at = now(), stopped_by_event = " + LANE_EVENT
                                        + ", stopped_reason = repeat('r', 501)"),
                Case.accepts("common.outbox_lanes.outbox_lanes_stopped_reason_length", "a reason of 500 characters")
                        .update(
                                "common.outbox_lanes",
                                "lane = 3",
                                "stopped_at = now(), stopped_by_event = " + LANE_EVENT
                                        + ", stopped_reason = repeat('r', 500)"),
                Case.violates("common.outbox_lanes.outbox_lanes_range", "a ninth lane")
                        .update("common.outbox_lanes", "lane = 7", "lane = 8"),
                Case.violates("common.outbox_lanes.outbox_lanes_range", "a lane below zero")
                        .update("common.outbox_lanes", "lane = 0", "lane = -1"),
                Case.accepts("common.outbox_lanes.outbox_lanes_range", "the first and the last lane, written again")
                        .delete("common.outbox_lanes", "lane = 0")
                        .copy("common.outbox_lanes", "lane = 1", "lane", "0")
                        .delete("common.outbox_lanes", "lane = 7")
                        .copy("common.outbox_lanes", "lane = 1", "lane", "7"),
                Case.violates("common.outbox_sent.outbox_sent_range", "a ninth lane")
                        .update("common.outbox_sent", "lane = 0", "lane = 8"),
                Case.violates("common.outbox_sent.outbox_sent_range", "a lane below zero")
                        .update("common.outbox_sent", "lane = 0", "lane = -1"),
                Case.accepts("common.outbox_sent.outbox_sent_range", "a position sent on the last lane")
                        .copy("common.outbox_sent", "lane = 0", "lane", "7"));
    }
}
