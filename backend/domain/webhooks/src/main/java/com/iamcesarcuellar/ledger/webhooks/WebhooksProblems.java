package com.iamcesarcuellar.ledger.webhooks;

import com.iamcesarcuellar.ledger.common.problem.ApiProblem;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;

/** The problems of webhooks. Each slug is documented in docs/api/problems.md. */
public final class WebhooksProblems {

    public static final String WEBHOOK_NOT_FOUND = "webhook-not-found";
    public static final String WEBHOOK_DELIVERY_NOT_FOUND = "webhook-delivery-not-found";
    public static final String WEBHOOK_URL_INVALID = "webhook-url-invalid";
    public static final String WEBHOOK_URL_NOT_ALLOWED = "webhook-url-not-allowed";
    public static final String WEBHOOK_EVENT_TYPE_NOT_OFFERED = "webhook-event-type-not-offered";
    public static final String WEBHOOK_NOT_ACTIVE = "webhook-not-active";

    private WebhooksProblems() {}

    public static ApiProblem webhookNotFound() {
        return new ApiProblem(
                HttpStatus.NOT_FOUND,
                WEBHOOK_NOT_FOUND,
                "Webhook not found",
                "No webhook destination with that identifier exists in this organization.");
    }

    public static ApiProblem deliveryNotFound() {
        return new ApiProblem(
                HttpStatus.NOT_FOUND,
                WEBHOOK_DELIVERY_NOT_FOUND,
                "Delivery not found",
                "The webhook destination has no delivery with that identifier.");
    }

    public static ApiProblem urlInvalid() {
        return new ApiProblem(
                HttpStatus.UNPROCESSABLE_CONTENT,
                WEBHOOK_URL_INVALID,
                "Invalid webhook URL",
                "A webhook destination is an absolute http or https URL of at most 2000 characters, with a host and "
                        + "without user information, a fragment or spaces.");
    }

    public static ApiProblem urlNotAllowed() {
        return new ApiProblem(
                HttpStatus.UNPROCESSABLE_CONTENT,
                WEBHOOK_URL_NOT_ALLOWED,
                "Webhook URL not allowed",
                "A webhook destination's host must resolve, and only to public addresses.");
    }

    public static ApiProblem eventTypeNotOffered(List<String> types) {
        return new ApiProblem(
                        HttpStatus.UNPROCESSABLE_CONTENT,
                        WEBHOOK_EVENT_TYPE_NOT_OFFERED,
                        "Event type not offered",
                        "Webhooks take the events of payments, their returns, refunds, payouts and reconciliation; "
                                + "movements, holds and seals are not offered. Not offered: " + String.join(", ", types)
                                + ".")
                .with("eventTypes", List.copyOf(types));
    }

    public static ApiProblem webhookNotActive(UUID webhookId, EndpointStatus status) {
        return new ApiProblem(
                        HttpStatus.CONFLICT,
                        WEBHOOK_NOT_ACTIVE,
                        "Webhook not active",
                        "The webhook destination is " + status.code() + ": resume it first.")
                .with("webhookId", webhookId)
                .with("webhookStatus", status.code());
    }
}
