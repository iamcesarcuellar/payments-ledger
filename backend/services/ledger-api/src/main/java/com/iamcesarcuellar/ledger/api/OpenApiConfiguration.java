package com.iamcesarcuellar.ledger.api;

import com.iamcesarcuellar.ledger.common.idempotency.IdempotencyKey;
import com.iamcesarcuellar.ledger.identity.ActiveOrganization;
import com.iamcesarcuellar.ledger.identity.Permission;
import com.iamcesarcuellar.ledger.identity.PersonOnly;
import com.iamcesarcuellar.ledger.identity.RequiresPermission;
import com.iamcesarcuellar.ledger.identity.RolePermissions;
import com.iamcesarcuellar.ledger.identity.web.ActiveOrganizationArgumentResolver;
import com.iamcesarcuellar.ledger.identity.web.AuthController;
import com.iamcesarcuellar.ledger.payments.rail.simulator.RailSignatures;
import com.iamcesarcuellar.ledger.payments.web.RailEndpoints;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.headers.Header;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import io.swagger.v3.oas.models.media.BooleanSchema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.media.UUIDSchema;
import io.swagger.v3.oas.models.parameters.HeaderParameter;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;
import io.swagger.v3.oas.models.tags.Tag;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springdoc.core.customizers.OperationCustomizer;
import org.springdoc.core.utils.SpringDocUtils;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.MethodParameter;

/**
 * The OpenAPI document, generated from the controllers and served at /api/v1/openapi. It describes the two ways to
 * authenticate (the panel's session cookie and an API token of the organization) and, in each operation, the permission
 * it asks for and which of the two may call it (ADR 101, 102, 112).
 */
@Configuration(proxyBeanMethods = false)
public class OpenApiConfiguration {

    private static final String SESSION = "session";
    private static final String API_TOKEN = "apiToken";

    private static final Tag SESSION_TAG =
            tag("Session", "Registering, signing in and out of the panel, and its CSRF token.");
    private static final Tag PAYOUTS_TAG =
            tag("Payouts", "Payouts to bank accounts, their destinations and the batches they travel in.");
    private static final Tag PRICING_TAG =
            tag("Pricing", "Fees, VAT, withholdings and the release schedule, the organization's and each merchant's.");
    private static final Tag RECONCILIATION_TAG =
            tag("Reconciliation", "Settlement files, their differences and adjustments, and the proof of balance.");
    private static final Tag REPORTS_TAG =
            tag("Reports", "The statement, the trial balance, a merchant's settlement and withholding summary.");
    private static final Tag DASHBOARD_TAG =
            tag("Dashboard", "What asks for attention, and the activity of recent periods.");
    private static final Tag ACCOUNTS_TAG = tag("Accounts", "The chart of accounts and the currencies it keeps.");
    private static final Tag MEMBERS_TAG =
            tag("Members", "The members of the organization, their roles, and the invitations that make them members.");

    /** The resource each controller serves, by the controller's name: the tag of its operations. */
    private static final Map<String, Tag> RESOURCES = Map.ofEntries(
            Map.entry("AuthController", SESSION_TAG),
            Map.entry("MeController", SESSION_TAG),
            Map.entry("OrganizationController", tag("Organization", "The person's organizations and the active one.")),
            Map.entry("MemberController", MEMBERS_TAG),
            Map.entry("InvitationController", MEMBERS_TAG),
            Map.entry(
                    "TokenController",
                    tag("API tokens", "The organization's API tokens: created in person, shown once, revoked.")),
            Map.entry(
                    "SecurityEventController",
                    tag(
                            "Security trail",
                            "Sign-ins, waits, sign-outs, tokens, invitations, roles and decisions: who, when, from where.")),
            Map.entry("AccountController", ACCOUNTS_TAG),
            Map.entry("CurrencyController", ACCOUNTS_TAG),
            Map.entry(
                    "WalletController", tag("Wallets", "Customer and merchant wallets, their holders and documents.")),
            Map.entry(
                    "WalletKeyController",
                    tag("Payment keys", "A wallet's keys at the simulated instant-payment rail, and its QR codes.")),
            Map.entry(
                    "BalanceController", tag("Balance", "An account's balance: what it holds and what is available.")),
            Map.entry("EntryController", tag("Entries", "Journal entries: recorded, read and reversed.")),
            Map.entry(
                    "MovementController",
                    tag("Movements", "Each line that moved an account, read from the movements projection.")),
            Map.entry("HoldController", tag("Holds", "Money set apart: placed, captured, released or expired.")),
            Map.entry(
                    "PaymentController",
                    tag("Payments", "Incoming payments through the simulated rail, their returns and their refunds.")),
            Map.entry("PayoutController", PAYOUTS_TAG),
            Map.entry("DestinationController", PAYOUTS_TAG),
            Map.entry("BatchController", PAYOUTS_TAG),
            Map.entry("PricingController", PRICING_TAG),
            Map.entry("MerchantPricingController", PRICING_TAG),
            Map.entry("ReconciliationController", RECONCILIATION_TAG),
            Map.entry("SettlementController", RECONCILIATION_TAG),
            Map.entry("ReportController", REPORTS_TAG),
            Map.entry("WithholdingSummaryController", REPORTS_TAG),
            Map.entry("WebhookController", tag("Webhooks", "Destinations of webhooks, their secrets and deliveries.")),
            Map.entry(
                    "SealController",
                    tag("Seals", "The sealed ledger: what waits for a seal, the chain and its check.")),
            Map.entry(
                    "InvariantController",
                    tag("Invariants", "The ledger's own rules, evaluated, with their results and failures.")),
            Map.entry(
                    "HealthController",
                    tag("Health", "The system's health: the outbox, the consumers, the projections and the jobs.")),
            Map.entry("AttentionController", DASHBOARD_TAG),
            Map.entry("ActivityController", DASHBOARD_TAG),
            Map.entry(
                    "RailEndpoints",
                    tag(
                            "Rail",
                            "Called by the simulated instant-payment rail, each message signed by a participant.")));

    private static Tag tag(String name, String description) {
        return new Tag().name(name).description(description);
    }

    static {
        // The active organization and the idempotency key are resolved from headers, not bound from the query string.
        SpringDocUtils.getConfig().addRequestWrapperToIgnore(ActiveOrganization.class, IdempotencyKey.class);
    }

    @Bean
    OpenAPI ledgerOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("payments-ledger API")
                        .version("v1")
                        .description("Double-entry ledger and payments engine, with incoming payments over a simulated "
                                + "instant-payment rail, their refunds, and what merchants are charged on them: a fee, the "
                                + "VAT on the fee, withholdings and a release schedule; and payouts to bank accounts in "
                                + "batches that a simulated bank answers when it closes its business day. Every fact is "
                                + "published as an event, at least once (docs/events describes each type and which order "
                                + "holds); an account's movements are read from a projection built from those events, and "
                                + "webhooks deliver the events of payments, returns, refunds and payouts, signed, at least "
                                + "once and in no particular order. The ledger is sealed in lots, each seal chained to the "
                                + "one before, and its reports are a statement, a trial balance and a merchant's settlement. "
                                + "Errors follow RFC 9457. A request is authenticated by the panel's session cookie or by an "
                                + "API token of the organization in the Authorization header (Bearer scheme): a bearer "
                                + "credential with scopes of this product's own, not OAuth; each operation says the "
                                + "permission it asks for. Organization data is scoped by the Organization-Id header (an API "
                                + "token's own organization when it is left out). Amounts are JSON integers of each "
                                + "currency's minor unit; rates are JSON integers in thousandths of a percent (1200 is "
                                + "1.2 %). Writes that record money movements require an Idempotency-Key header; other "
                                + "creations accept one. Requests are counted per session, per API token and per address "
                                + "of the client, and failed sign-ins per account as well: past the count the answer is "
                                + "429 too-many-requests with a Retry-After header. A request body has at most 1 MiB. The "
                                + "guide is in docs/api.")
                        .license(new License().name("MIT").url("https://opensource.org/license/mit"))
                        // No person and no e-mail: the repository is where to ask.
                        .contact(new Contact()
                                .name("payments-ledger")
                                .url("https://github.com/iamcesarcuellar/payments-ledger")))
                // The resources the operations are grouped by, each declared once with what it covers.
                .tags(RESOURCES.values().stream()
                        .distinct()
                        .sorted(java.util.Comparator.comparing(Tag::getName))
                        .toList())
                // Where it is served from, whatever the host that asked: the same document on every instance (ADR 142).
                .servers(List.of(new Server().url("/").description("The address this document was read from")))
                .components(
                        new Components()
                                .addSecuritySchemes(
                                        SESSION,
                                        new SecurityScheme()
                                                .type(SecurityScheme.Type.APIKEY)
                                                .in(SecurityScheme.In.COOKIE)
                                                .name("ledger_session")
                                                .description(
                                                        "The panel's session, opened by POST /api/v1/auth/login. Writes also send "
                                                                + "the X-XSRF-TOKEN header with the value of the XSRF-TOKEN cookie. Over "
                                                                + "HTTPS both cookies are Secure and named with the __Host- prefix: "
                                                                + "__Host-ledger_session and __Host-XSRF-TOKEN."))
                                .addSecuritySchemes(
                                        API_TOKEN,
                                        new SecurityScheme()
                                                .type(SecurityScheme.Type.HTTP)
                                                .scheme("bearer")
                                                .bearerFormat("plt_ and 43 characters")
                                                .description(
                                                        "An API token of the organization (Authorization: Bearer plt_...), created by "
                                                                + "an owner or an admin and shown once: a bearer credential with scopes, of this "
                                                                + "product's own (not OAuth). It acts only within its organization, with at most "
                                                                + "its scopes and at most what its creator may do; it needs no CSRF token. An "
                                                                + "unknown, revoked or expired token is answered 401 token-invalid."))
                                .addSecuritySchemes(
                                        "railSignature",
                                        new SecurityScheme()
                                                .type(SecurityScheme.Type.APIKEY)
                                                .in(SecurityScheme.In.HEADER)
                                                .name(RailSignatures.SIGNATURE_HEADER)
                                                .description(
                                                        "Only for /rail: a participant's signature of each message (ADR 42).")));
    }

    /**
     * Each operation's credentials and permission: who may call it (a session, an API token, or neither for signing in)
     * and, when it asks for one, the permission, as a sentence of its description and as {@code x-permission}.
     */
    @Bean
    OperationCustomizer permissions() {
        return (operation, handlerMethod) -> {
            if (handlerMethod.getBeanType() == RailEndpoints.class) {
                operation.setDescription(append(
                        operation.getDescription(),
                        "Called by the simulated instant-payment rail: its body is an ISO 20022 message, signed by one of"
                                + " its participants (ADR 42), and so is the answer."));
                return operation;
            }
            if (handlerMethod.getBeanType() == AuthController.class) {
                operation.setSecurity(List.of());
                operation.setDescription(append(
                        operation.getDescription(),
                        "Needs no credential: the panel calls it to open or close its session. A write sends the CSRF"
                                + " token of the XSRF-TOKEN cookie (__Host-XSRF-TOKEN over HTTPS) in the X-XSRF-TOKEN"
                                + " header, and only there."));
                return operation;
            }
            if (handlerMethod.hasMethodAnnotation(PersonOnly.class)) {
                operation.setSecurity(List.of(new SecurityRequirement().addList(SESSION)));
                operation.addExtension("x-person-only", true);
                operation.setDescription(
                        append(
                                operation.getDescription(),
                                "Only a person signed in to the panel calls this; an API token is answered 403 person-required."));
                return operation;
            }
            RequiresPermission required = handlerMethod.getMethodAnnotation(RequiresPermission.class);
            if (required == null) {
                operation.setSecurity(List.of(
                        new SecurityRequirement().addList(SESSION), new SecurityRequirement().addList(API_TOKEN)));
                return operation;
            }
            Permission permission = required.value();
            boolean peopleOnly = RolePermissions.isPeopleOnly(permission);
            operation.addExtension("x-permission", permission.code());
            if (required.also().length > 0) {
                operation.addExtension(
                        "x-also-permissions",
                        Arrays.stream(required.also()).map(Permission::code).toList());
            }
            String also = required.also().length == 0
                    ? ""
                    : " Some requests also ask for "
                            + Arrays.stream(required.also())
                                    .map(Permission::code)
                                    .collect(Collectors.joining(", ")) + ".";
            if (peopleOnly) {
                operation.setSecurity(List.of(new SecurityRequirement().addList(SESSION)));
                operation.addExtension("x-person-only", true);
                operation.setDescription(append(
                        operation.getDescription(),
                        "Requires the permission " + permission.code()
                                + ", which only a person holds: an API token cannot call this." + also));
            } else {
                operation.setSecurity(List.of(
                        new SecurityRequirement().addList(SESSION), new SecurityRequirement().addList(API_TOKEN)));
                operation.setDescription(append(
                        operation.getDescription(),
                        "Requires the permission " + permission.code()
                                + ": with a session, the member's role grants it; with an API token, its scopes include it and "
                                + "its creator's role grants it." + also));
            }
            return operation;
        };
    }

    /** Each operation under the resource its controller serves, never the controller's own name. */
    @Bean
    OperationCustomizer resourceTags() {
        return (operation, handlerMethod) -> {
            Tag resource = RESOURCES.get(handlerMethod.getBeanType().getSimpleName());
            if (resource != null) {
                operation.setTags(List.of(resource.getName()));
            }
            return operation;
        };
    }

    private static String append(String description, String sentence) {
        return description == null || description.isBlank() ? sentence : description + "\n\n" + sentence;
    }

    /**
     * The rail's endpoints take no session: each message is signed by a participant (ADR 42), with the three
     * headers documented here, and answered with the same three headers over the answer.
     */
    @Bean
    OperationCustomizer railSignatureHeaders() {
        return (operation, handlerMethod) -> {
            if (handlerMethod.getBeanType() != RailEndpoints.class) {
                return operation;
            }
            operation.setSecurity(java.util.List.of(new SecurityRequirement().addList("railSignature")));
            operation.addParametersItem(new HeaderParameter()
                    .name(RailSignatures.PARTICIPANT_HEADER)
                    .required(true)
                    .description("The participant of the ledger the message is for: six digits.")
                    .schema(new StringSchema().pattern("^[0-9]{6}$")));
            operation.addParametersItem(new HeaderParameter()
                    .name(RailSignatures.TIMESTAMP_HEADER)
                    .required(true)
                    .description(
                            "When the message was signed, in Unix seconds; refused outside a window of 30 seconds.")
                    .schema(new StringSchema().pattern("^[0-9]{1,12}$")));
            operation.addParametersItem(new HeaderParameter()
                    .name(RailSignatures.SIGNATURE_HEADER)
                    .required(true)
                    .description(
                            "v1= and the URL-safe Base64 of HMAC-SHA256, with the participant's shared secret, over "
                                    + "rail-v1, the participant, the timestamp, the method, the path and the hexadecimal SHA-256 "
                                    + "of the body, one per line. Answers carry the same headers, signed over rail-v1-response, "
                                    + "the participant, their timestamp, the HTTP status, the request's signature and the "
                                    + "SHA-256 of their body.")
                    .schema(new StringSchema()));
            return operation;
        };
    }

    /** Every operation that acts on an organization documents the header that chooses it. */
    @Bean
    OperationCustomizer organizationHeader() {
        return (operation, handlerMethod) -> {
            boolean scoped = Arrays.stream(handlerMethod.getMethodParameters())
                    .anyMatch(parameter -> parameter.getParameterType() == ActiveOrganization.class);
            if (scoped) {
                operation.addParametersItem(new HeaderParameter()
                        .name(ActiveOrganizationArgumentResolver.HEADER)
                        .required(false)
                        .description("The organization the request acts on. Required with a session, whose member must "
                                + "belong to it; with an API token it may be left out, and any organization but the "
                                + "token's own is answered 404 organization-not-found.")
                        .schema(new UUIDSchema()));
            }
            return operation;
        };
    }

    /**
     * Writes that take an idempotency key document the header (required or optional) and the header that
     * marks a replayed answer.
     */
    @Bean
    OperationCustomizer idempotencyKeyHeader() {
        return (operation, handlerMethod) -> {
            MethodParameter key = Arrays.stream(handlerMethod.getMethodParameters())
                    .filter(parameter -> parameter.getParameterType() == IdempotencyKey.class)
                    .findFirst()
                    .orElse(null);
            if (key != null) {
                boolean required = key.hasParameterAnnotation(IdempotencyKey.Required.class);
                operation.addParametersItem(new HeaderParameter()
                        .name(IdempotencyKey.HEADER)
                        .required(required)
                        .description("A key of the client's choosing for this one operation (8 to 128 letters, digits, "
                                + "dots, underscores, colons or hyphens; a random UUID is usual), bare or as a "
                                + "Structured Field string. Retrying with the same key and the same request answers "
                                + "the first response again without executing anything; the same key with another "
                                + "request answers 422 idempotency-key-reused. Keys are honoured for 24 hours, in the "
                                + "organization and for the caller (the member, or the API token)."
                                + (required ? " Required: this operation records money movements." : ""))
                        .schema(new StringSchema().pattern("^\"?[A-Za-z0-9._:-]{8,128}\"?$")));
                if (operation.getResponses() != null) {
                    operation.getResponses().forEach((status, response) -> {
                        if (status.startsWith("2")) {
                            response.addHeaderObject(
                                    IdempotencyKey.REPLAYED_HEADER,
                                    new Header()
                                            .description(
                                                    "true when this answer repeats the stored response of an earlier "
                                                            + "request with the same key; absent otherwise.")
                                            .schema(new BooleanSchema()));
                        }
                    });
                }
            }
            return operation;
        };
    }
}
