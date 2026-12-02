package com.iamcesarcuellar.ledger.tests.guarantees;

import java.util.List;

/** The guarantees of the webhooks schema: destinations, deliveries and their attempts. */
final class WebhooksCases {

    private static final String ENDPOINT = "id = ${webhook}";
    private static final String DELIVERED = "organization_id = ${org} AND status = 'delivered'";
    private static final String ATTEMPT = "delivery_id = ${delivery}";
    // An identifier of version 4 carries no instant, so no instant is its own.
    private static final String VERSION_4 = "'6f1c2a3b-4d5e-4f60-8a7b-9c0d1e2f3a4b'";

    private WebhooksCases() {}

    static List<Case> cases() {
        return List.of(
                Case.violates("webhooks.endpoints.endpoints_created_at_is_id_time", "a creation after its identifier")
                        .update("webhooks.endpoints", ENDPOINT, "created_at = created_at + interval '1 second'"),
                Case.violates("webhooks.endpoints.endpoints_created_at_is_id_time", "an identifier of version 4")
                        .copy("webhooks.endpoints", ENDPOINT, "id", VERSION_4),
                Case.violates("webhooks.endpoints.endpoints_description_length", "an empty description")
                        .update("webhooks.endpoints", ENDPOINT, "description = ''"),
                Case.violates("webhooks.endpoints.endpoints_description_length", "a description of 201 characters")
                        .update("webhooks.endpoints", ENDPOINT, "description = repeat('d', 201)"),
                Case.violates("webhooks.endpoints.endpoints_description_length", "a description with spaces around it")
                        .update("webhooks.endpoints", ENDPOINT, "description = ' ' || description"),
                Case.accepts("webhooks.endpoints.endpoints_description_length", "a description of 200 characters")
                        .update("webhooks.endpoints", ENDPOINT, "description = repeat('d', 200)"),
                Case.violates("webhooks.endpoints.endpoints_disabled_reason", "a destination disabled with no reason")
                        .update("webhooks.endpoints", ENDPOINT, "status = 'disabled'"),
                Case.violates("webhooks.endpoints.endpoints_disabled_reason", "an active destination with a reason")
                        .update("webhooks.endpoints", ENDPOINT, "disabled_reason = 'by_member'"),
                Case.violates("webhooks.endpoints.endpoints_disabled_reason", "a reason that does not exist")
                        .update("webhooks.endpoints", ENDPOINT, "status = 'disabled', disabled_reason = 'bogus'"),
                Case.accepts("webhooks.endpoints.endpoints_disabled_reason", "a destination disabled by its failures")
                        .update(
                                "webhooks.endpoints",
                                ENDPOINT,
                                "status = 'disabled', disabled_reason = 'consecutive_failures'"),
                Case.violates("webhooks.endpoints.endpoints_event_types_count", "a destination that takes no type")
                        .update("webhooks.endpoints", ENDPOINT, "event_types = '{}'"),
                Case.violates("webhooks.endpoints.endpoints_event_types_count", "a destination that takes 51 types")
                        .update(
                                "webhooks.endpoints",
                                ENDPOINT,
                                "event_types = array_fill('payment.completed'::text, ARRAY[51])"),
                Case.accepts("webhooks.endpoints.endpoints_event_types_count", "a destination that takes one type")
                        .update("webhooks.endpoints", ENDPOINT, "event_types = '{payment.completed}'"),
                Case.accepts("webhooks.endpoints.endpoints_event_types_count", "a destination that takes 50 types")
                        .update(
                                "webhooks.endpoints",
                                ENDPOINT,
                                "event_types = array_fill('payment.completed'::text, ARRAY[50])"),
                Case.violates("webhooks.endpoints.endpoints_failures_range", "failures below zero")
                        .update("webhooks.endpoints", ENDPOINT, "consecutive_failures = -1"),
                Case.violates("webhooks.endpoints.endpoints_organization_key", "the key a delivery names, twice")
                        .without("webhooks.endpoints", "endpoints_pkey")
                        .copy("webhooks.endpoints", ENDPOINT),
                Case.violates("webhooks.endpoints.endpoints_secret_sealed", "a secret kept as it is")
                        .update("webhooks.endpoints", ENDPOINT, "secret = 'whsec_' || repeat('s', 40)"),
                Case.violates("webhooks.endpoints.endpoints_secret_sealed", "a sealing too short to hold a secret")
                        .update("webhooks.endpoints", ENDPOINT, "secret = 'v1.tests-1.' || repeat('A', 37)"),
                Case.accepts("webhooks.endpoints.endpoints_secret_sealed", "a secret sealed again under another key")
                        .update("webhooks.endpoints", ENDPOINT, "secret = 'v1.tests-2.' || repeat('A', 38)"),
                Case.violates("webhooks.endpoints.endpoints_status_known", "a status that does not exist")
                        .update("webhooks.endpoints", ENDPOINT, "status = 'bogus'"),
                Case.violates("webhooks.endpoints.endpoints_url_format", "an address that is not http")
                        .update("webhooks.endpoints", ENDPOINT, "url = 'ftp://example.test/hook'"),
                Case.violates("webhooks.endpoints.endpoints_url_format", "an address with a space in its host")
                        .update("webhooks.endpoints", ENDPOINT, "url = 'http://exa mple.test/hook'"),
                Case.violates("webhooks.endpoints.endpoints_url_format", "an address of 2001 characters")
                        .update("webhooks.endpoints", ENDPOINT, "url = 'http://' || repeat('a', 1994)"),
                Case.accepts("webhooks.endpoints.endpoints_url_format", "an address of 2000 characters")
                        .update("webhooks.endpoints", ENDPOINT, "url = 'http://' || repeat('a', 1993)"),
                Case.violates("webhooks.deliveries.deliveries_attempts_range", "attempts below zero")
                        .update("webhooks.deliveries", DELIVERED, "attempts = -1"),
                Case.violates("webhooks.deliveries.deliveries_created_at_is_id_time", "a creation after its identifier")
                        .update("webhooks.deliveries", DELIVERED, "created_at = created_at + interval '1 second'"),
                Case.violates("webhooks.deliveries.deliveries_created_at_is_id_time", "an identifier of version 4")
                        .copy("webhooks.deliveries", DELIVERED, "id", VERSION_4),
                Case.violates("webhooks.deliveries.deliveries_delivered_at", "a delivery delivered at no instant")
                        .update("webhooks.deliveries", DELIVERED, "delivered_at = NULL"),
                Case.violates("webhooks.deliveries.deliveries_failed_at", "a delivery failed at no instant")
                        .update("webhooks.deliveries", DELIVERED, "status = 'failed'"),
                Case.violates("webhooks.deliveries.deliveries_pending_scheduled", "pending with no next attempt")
                        .update("webhooks.deliveries", DELIVERED, "status = 'pending'"),
                Case.violates("webhooks.deliveries.deliveries_pending_scheduled", "delivered with a next attempt")
                        .update("webhooks.deliveries", DELIVERED, "next_attempt_at = now()"),
                Case.accepts("webhooks.deliveries.deliveries_pending_scheduled", "a delivery scheduled again")
                        .update("webhooks.deliveries", DELIVERED, "status = 'pending', next_attempt_at = now()"),
                Case.violates("webhooks.deliveries.deliveries_resend_complete", "a resend asked for by no one")
                        .update("webhooks.deliveries", DELIVERED, "resend_requested_at = now()"),
                Case.violates("webhooks.deliveries.deliveries_status_known", "a status that does not exist")
                        .update("webhooks.deliveries", DELIVERED, "status = 'bogus'"),
                Case.violates("webhooks.deliveries.deliveries_once", "one event to one destination twice")
                        .copy("webhooks.deliveries", DELIVERED, "id", "pg_temp.id_like(id)"),
                Case.violates("webhooks.deliveries.deliveries_endpoint_fk", "a destination that does not exist")
                        .update("webhooks.deliveries", DELIVERED, "endpoint_id = uuidv7()"),
                Case.violates("webhooks.deliveries.deliveries_endpoint_fk", "a destination of another organization")
                        .update(
                                "webhooks.deliveries",
                                DELIVERED,
                                "organization_id = "
                                        + "(SELECT id FROM identity.organizations WHERE id <> ${org} LIMIT 1)"),
                Case.violates("webhooks.attempts.attempts_duration_range", "a duration below zero")
                        .copy("webhooks.attempts", ATTEMPT, "number", "number + 100", "duration_ms", "-1"),
                Case.accepts("webhooks.attempts.attempts_duration_range", "an attempt that took no time")
                        .copy("webhooks.attempts", ATTEMPT, "number", "100", "duration_ms", "0"),
                Case.violates("webhooks.attempts.attempts_number_range", "an attempt numbered zero")
                        .copy("webhooks.attempts", ATTEMPT, "number", "0"),
                Case.violates("webhooks.attempts.attempts_outcome_known", "an outcome that does not exist")
                        .copy("webhooks.attempts", ATTEMPT, "number", "number + 100", "outcome", "'bogus'"),
                Case.violates("webhooks.attempts.attempts_status_range", "an HTTP status of 99")
                        .copy("webhooks.attempts", ATTEMPT, "number", "number + 100", "status_code", "99"),
                Case.violates("webhooks.attempts.attempts_status_range", "an HTTP status of 600")
                        .copy("webhooks.attempts", ATTEMPT, "number", "number + 100", "status_code", "600"),
                Case.accepts("webhooks.attempts.attempts_status_range", "HTTP statuses of 100 and 599")
                        .copy("webhooks.attempts", ATTEMPT, "number", "101", "status_code", "100")
                        .copy("webhooks.attempts", ATTEMPT, "number", "102", "status_code", "599"),
                Case.violates("webhooks.attempts.attempts_status_where_answered", "a timeout with an HTTP status")
                        .copy("webhooks.attempts", ATTEMPT, "number", "number + 100", "outcome", "'timeout'"),
                Case.violates("webhooks.attempts.attempts_status_where_answered", "an HTTP error with no status")
                        .copy(
                                "webhooks.attempts",
                                ATTEMPT,
                                "number",
                                "number + 100",
                                "outcome",
                                "'http_error'",
                                "status_code",
                                "NULL"),
                Case.accepts("webhooks.attempts.attempts_status_where_answered", "a failed connection with no status")
                        .copy(
                                "webhooks.attempts",
                                ATTEMPT,
                                "number",
                                "103",
                                "outcome",
                                "'connection_error'",
                                "status_code",
                                "NULL",
                                "error",
                                "'connection refused'"),
                Case.violates("webhooks.attempts.attempts_append_only", "an attempt's duration changed")
                        .update("webhooks.attempts", ATTEMPT, "duration_ms = duration_ms + 1")
                        .state("23001"),
                Case.violates("webhooks.attempts.attempts_append_only", "an attempt deleted")
                        .delete("webhooks.attempts", ATTEMPT)
                        .state("23001"));
    }
}
