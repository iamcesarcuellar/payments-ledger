package com.iamcesarcuellar.ledger.api;

import com.iamcesarcuellar.ledger.common.events.EventCatalog;
import com.iamcesarcuellar.ledger.common.idempotency.IdempotencyKey;
import com.iamcesarcuellar.ledger.common.problem.ApiProblems;
import com.iamcesarcuellar.ledger.common.web.Downloads;
import com.iamcesarcuellar.ledger.identity.ActiveOrganization;
import com.iamcesarcuellar.ledger.identity.Permission;
import com.iamcesarcuellar.ledger.identity.PersonOnly;
import com.iamcesarcuellar.ledger.identity.RequiresPermission;
import com.iamcesarcuellar.ledger.identity.RolePermissions;
import com.iamcesarcuellar.ledger.identity.web.ActiveOrganizationArgumentResolver;
import com.iamcesarcuellar.ledger.identity.web.AuthController;
import com.iamcesarcuellar.ledger.ledger.Holds;
import com.iamcesarcuellar.ledger.ledger.Money;
import com.iamcesarcuellar.ledger.payments.rail.simulator.RailSignatures;
import com.iamcesarcuellar.ledger.payments.web.RailEndpoints;
import com.iamcesarcuellar.ledger.pricing.PricingLimits;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.headers.Header;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import io.swagger.v3.oas.models.media.BooleanSchema;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.IntegerSchema;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.media.UUIDSchema;
import io.swagger.v3.oas.models.parameters.HeaderParameter;
import io.swagger.v3.oas.models.parameters.Parameter;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;
import io.swagger.v3.oas.models.tags.Tag;
import jakarta.validation.constraints.NotBlank;
import java.lang.reflect.Field;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.RecordComponent;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springdoc.core.customizers.OperationCustomizer;
import org.springdoc.core.utils.SpringDocUtils;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.MethodParameter;
import org.springframework.util.ReflectionUtils;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

/**
 * The OpenAPI document, generated from the controllers and served at /api/v1/openapi. It describes the two ways to
 * authenticate (the panel's session cookie and an API token of the organization) and, in each operation, the permission
 * it asks for and which of the two may call it (ADR 101, 102, 112).
 */
@Configuration(proxyBeanMethods = false)
public class OpenApiConfiguration {

    private static final String SESSION = "session";
    private static final String API_TOKEN = "apiToken";
    private static final String PROBLEM = "Problem";
    private static final String PROBLEM_ANSWER =
            "An error, as a problem (RFC 9457): its type names it in the catalog of problems (docs/api/problems.md).";
    /** The query parameters that carry an instant, read as text by the operations themselves. */
    private static final Set<String> INSTANTS = Set.of("from", "to");

    private static final Tag SESSION_TAG =
            tag("Session", "Registering, signing in and out of the panel, and its CSRF token.");
    private static final Tag PAYOUTS_TAG =
            tag("Payouts", "Payouts to bank accounts, their destinations and the batches they travel in.");
    private static final Tag PRICING_TAG =
            tag("Pricing", "Fees, VAT, withholdings and the release delay, the organization's and each merchant's.");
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
                    "BalanceController",
                    tag("Balance", "The organization's balance, by purpose of its chart and by currency.")),
            Map.entry("EntryController", tag("Entries", "Journal entries: recorded, read and reversed.")),
            Map.entry(
                    "MovementController",
                    tag("Movements", "Each line that moved an account, read from the movements projection.")),
            Map.entry(
                    "HoldController",
                    tag("Holds", "Holds that set money apart: placed, captured, released or expired.")),
            Map.entry(
                    "PaymentController",
                    tag("Payments", "Incoming payments through the simulated rail, their returns and their refunds.")),
            Map.entry("PayoutController", PAYOUTS_TAG),
            Map.entry("DestinationController", PAYOUTS_TAG),
            Map.entry("BatchController", PAYOUTS_TAG),
            Map.entry("PricingController", PRICING_TAG),
            Map.entry("MerchantPricingController", PRICING_TAG),
            Map.entry("ReconciliationController", RECONCILIATION_TAG),
            Map.entry("SettlementController", REPORTS_TAG),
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

    /**
     * The document carries the product's version, which the build writes into the API's settings (ADR 301); an
     * application started without them, as the tests' is, says it is unreleased, as an image built without one does.
     */
    @Bean
    OpenAPI ledgerOpenApi(@Value("${spring.application.version:unreleased}") String version) {
        return new OpenAPI()
                .info(new Info()
                        .title("payments-ledger API")
                        .version(version)
                        .description("Double-entry ledger and payments engine, with incoming payments over a simulated "
                                + "instant-payment rail, their refunds, and what merchants are charged on them: a fee, the "
                                + "VAT on the fee, withholdings and a release delay; and payouts to bank accounts in "
                                + "batches that a simulated bank answers when it closes its business day. Every fact is "
                                + "published as an event, at least once (docs/events describes each type and which order "
                                + "holds); an account's movements are read from a projection built from those events, and "
                                + "webhooks deliver the events of payments, returns, refunds, payouts and reconciliation, "
                                + "signed and in no particular order, trying each delivery again until it succeeds or its "
                                + "attempts run out. The ledger is sealed in lots, each seal chained to the "
                                + "one before, and its reports are a statement, a trial balance and a merchant's settlement. "
                                + "Errors follow RFC 9457. A request is authenticated by the panel's session cookie or by an "
                                + "API token of the organization in the Authorization header (Bearer scheme): a bearer "
                                + "credential with scopes of this product's own, not OAuth; each operation says the "
                                + "permission it asks for. Organization data is scoped by the Organization-Id header (an API "
                                + "token's own organization when it is left out). Amounts are JSON integers of each "
                                + "currency's minor unit; rates are JSON integers in thousandths of a percent (1200 is "
                                + "1.2 %). Each write says whether it requires an Idempotency-Key header, accepts one or "
                                + "reads none. Requests are counted against their session or API token, or against the "
                                + "client's address when they carry neither, and failed sign-ins per account and per "
                                + "address as well: past a count the answer is 429 too-many-requests with a Retry-After "
                                + "header. A request body has at most 1 MiB. The guide is in docs/api.")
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
                .components(new Components()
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
                                        .description("Only for /rail: a participant's signature of each message."))
                        .addSchemas(PROBLEM, problemSchema()));
    }

    /**
     * The body of every error the API answers (RFC 9457), as application/problem+json. Its members beyond these five
     * depend on the type, and the catalog (docs/api/problems.md) says each one's.
     */
    private static Schema<?> problemSchema() {
        ObjectSchema problem = new ObjectSchema();
        problem.addProperty(
                "type",
                new StringSchema()
                        .format("uri")
                        .description("The type's address: the catalog of problems (docs/api/problems.md) and, after"
                                + " #, its identifier, such as insufficient-funds."));
        problem.addProperty(
                "title", new StringSchema().description("The type's title, the same for every answer of it."));
        problem.addProperty(
                "status", new IntegerSchema().format("int32").description("The answer's HTTP status, repeated."));
        problem.addProperty("detail", new StringSchema().description("What happened to this request, in a sentence."));
        problem.addProperty(
                "instance",
                new StringSchema().format("uri-reference").description("The path the request was sent to."));
        problem.setRequired(List.of("type", "title", "status", "detail"));
        problem.setAdditionalProperties(true);
        return problem;
    }

    /**
     * What each operation answers (ADR 297): the successes it declares with {@code @ApiResponse}, when it declares any,
     * and no other (springdoc would add a 200 beside them); and every error, of whatever status, as a problem in
     * application/problem+json, whose types the operation lists in {@code x-problems} beside the common ones.
     */
    @Bean
    OperationCustomizer answers() {
        return (operation, handlerMethod) -> {
            Set<String> declared = Arrays.stream(handlerMethod
                            .getMethod()
                            .getAnnotationsByType(io.swagger.v3.oas.annotations.responses.ApiResponse.class))
                    .map(io.swagger.v3.oas.annotations.responses.ApiResponse::responseCode)
                    .collect(Collectors.toSet());
            if (!declared.isEmpty()) {
                operation.getResponses().keySet().removeIf(status -> !declared.contains(status));
            }
            boolean rail = handlerMethod.getBeanType() == RailEndpoints.class;
            operation.getResponses().forEach((status, response) -> {
                if (response.getHeaders() != null && response.getHeaders().get("Location") != null) {
                    // The path of what was created, relative to the API's address (@ApiResponse names the header).
                    response.getHeaders().get("Location").setSchema(new StringSchema().format("uri-reference"));
                }
                Set<String> types = response.getContent() == null
                        ? Set.of()
                        : response.getContent().keySet();
                if (!rail && (types.contains("application/xml") || types.contains("text/csv"))) {
                    // Every file leaves the same way, with the headers Downloads gives it (ADR 167); the XML ones also
                    // say their digest.
                    Downloads.declared()
                            .forEach((header, meaning) -> response.addHeaderObject(header, textHeader(meaning)));
                    if (types.contains("application/xml")) {
                        response.addHeaderObject(
                                "Repr-Digest",
                                textHeader("The file's SHA-256 in Base64, as sha-256=:digest: (RFC 9530)."));
                    }
                }
            });
            for (String statuses : List.of("4XX", "5XX")) {
                operation
                        .getResponses()
                        .addApiResponse(
                                statuses,
                                new ApiResponse()
                                        .description(PROBLEM_ANSWER)
                                        .content(new Content()
                                                .addMediaType(
                                                        org.springframework.http.MediaType
                                                                .APPLICATION_PROBLEM_JSON_VALUE,
                                                        new MediaType()
                                                                .schema(new Schema<>()
                                                                        .$ref("#/components/schemas/" + PROBLEM)))));
            }
            if (rail) {
                // The rail's answers are signed over their status and body (ADR 42): all of them but the refusal of
                // a signature, which has no participant to sign for.
                operation.getResponses().values().forEach(response -> {
                    response.addHeaderObject(
                            RailSignatures.PARTICIPANT_HEADER,
                            textHeader(
                                    "The participant the answer is signed for; absent when a signature was refused."));
                    response.addHeaderObject(
                            RailSignatures.TIMESTAMP_HEADER,
                            textHeader("When the answer was signed, in Unix seconds; absent when a signature was"
                                    + " refused."));
                    response.addHeaderObject(
                            RailSignatures.SIGNATURE_HEADER,
                            textHeader("The answer's signature, as the request's header describes it; absent when a"
                                    + " signature was refused."));
                });
            }
            return operation;
        };
    }

    private static Header textHeader(String description) {
        return new Header().description(description).schema(new StringSchema());
    }

    /**
     * An instant in the query is text the operation reads itself, to answer its own problem when it is not one: the
     * document says what it is, an ISO 8601 instant (date-time).
     */
    @Bean
    OperationCustomizer instants() {
        return (operation, handlerMethod) -> {
            if (operation.getParameters() != null) {
                operation.getParameters().stream()
                        .filter(parameter -> "query".equals(parameter.getIn())
                                && INSTANTS.contains(parameter.getName())
                                && is(parameter.getSchema(), "string")
                                && parameter.getSchema().getFormat() == null)
                        .forEach(parameter -> parameter.getSchema().setFormat("date-time"));
            }
            return operation;
        };
    }

    /**
     * A page's size goes from 1 to the most its controller serves ({@code MAX_LIMIT}, which it checks before it reads
     * anything): the document says both bounds. A paged list whose controller has no such bound stops the start.
     */
    @Bean
    OperationCustomizer pageSizes() {
        return (operation, handlerMethod) -> {
            if (operation.getParameters() == null) {
                return operation;
            }
            operation.getParameters().stream()
                    .filter(parameter -> "query".equals(parameter.getIn())
                            && "limit".equals(parameter.getName())
                            && is(parameter.getSchema(), "integer"))
                    .forEach(parameter -> {
                        Field bound = ReflectionUtils.findField(handlerMethod.getBeanType(), "MAX_LIMIT", int.class);
                        if (bound == null) {
                            throw new IllegalStateException(
                                    handlerMethod.getBeanType().getSimpleName()
                                            + " serves pages and has no MAX_LIMIT to bound their size");
                        }
                        ReflectionUtils.makeAccessible(bound);
                        parameter.getSchema().setMinimum(BigDecimal.ONE);
                        parameter.getSchema().setMaximum(BigDecimal.valueOf((int)
                                ReflectionUtils.getField(bound, null)));
                    });
            return operation;
        };
    }

    /**
     * What the annotations cannot say, taken from the code that enforces it (ADR 297): a text that may not be blank has
     * at least one character (springdoc writes the {@code @Size} minimum, 0, over its {@code @NotBlank}); an entry has
     * from {@link Money#MIN_LINES} to {@link Money#MAX_LINES} lines and each amount goes from 1 to
     * {@link Money#MAX_AMOUNT}; a hold lasts from {@link Holds#MIN_EXPIRY} to {@link Holds#MAX_EXPIRY}; a release delay
     * is at most {@link PricingLimits#MAX_RELEASE_DELAY}; an API token holds one or more scopes, each one a person need
     * not keep for themselves; a webhook destination takes 1 to 64 types of event (EndpointService), each one offered
     * to webhooks. A schema or a property named here that the document lacks stops the start.
     */
    @Bean
    OpenApiCustomizer constraints(@Qualifier("requestMappingHandlerMapping") RequestMappingHandlerMapping mappings) {
        Map<String, Set<String>> notBlank = new TreeMap<>();
        Set<Class<?>> read = new HashSet<>();
        mappings.getHandlerMethods()
                .values()
                .forEach(method -> Arrays.stream(method.getMethodParameters())
                        .filter(parameter -> parameter.hasParameterAnnotation(RequestBody.class))
                        .forEach(parameter -> notBlank(parameter.getParameterType(), notBlank, read)));
        List<String> scopes = Arrays.stream(Permission.values())
                .filter(permission -> !RolePermissions.isPeopleOnly(permission))
                .map(Permission::code)
                .toList();
        List<String> eventTypes = EventCatalog.offeredToWebhooks().stream()
                .map(EventCatalog.EventType::name)
                .toList();
        BigDecimal largest = BigDecimal.valueOf(Money.MAX_AMOUNT);
        return openApi -> {
            notBlank.forEach((name, fields) -> fields.forEach(field -> {
                Schema<?> text = property(openApi, name, field);
                if (text.getMinLength() == null || text.getMinLength() < 1) {
                    text.setMinLength(1);
                }
            }));
            Schema<?> lines = property(openApi, "CreateEntryRequest", "lines");
            lines.setMinItems(Money.MIN_LINES);
            lines.setMaxItems(Money.MAX_LINES);
            for (String amount :
                    List.of("LineRequest", "CreateHoldRequest", "CaptureHoldRequest", "CaptureDestinationRequest")) {
                property(openApi, amount, "amount").minimum(BigDecimal.ONE).maximum(largest);
            }
            property(openApi, "CreateHoldRequest", "expiresIn")
                    .minimum(BigDecimal.valueOf(Holds.MIN_EXPIRY.toSeconds()))
                    .maximum(BigDecimal.valueOf(Holds.MAX_EXPIRY.toSeconds()));
            property(openApi, "ReleaseRequest", "delaySeconds")
                    .minimum(BigDecimal.ZERO)
                    .maximum(BigDecimal.valueOf(PricingLimits.MAX_RELEASE_DELAY.toSeconds()));
            Schema<?> asked = property(openApi, "CreateTokenRequest", "scopes");
            asked.setMinItems(1);
            closed(asked.getItems(), scopes);
            openApi.getComponents().getSchemas().get("CreateTokenRequest").addRequiredItem("scopes");
            closed(property(openApi, "TokenResponse", "scopes").getItems(), scopes);
            Schema<?> taken = property(openApi, "CreateWebhookRequest", "eventTypes");
            taken.setMinItems(1);
            taken.setMaxItems(64);
            closed(taken.getItems(), eventTypes);
            closed(property(openApi, "WebhookResponse", "eventTypes").getItems(), eventTypes);
        };
    }

    /** The texts of a request record, and of the records it holds, that may not be blank, by schema. */
    private static void notBlank(Class<?> type, Map<String, Set<String>> found, Set<Class<?>> read) {
        if (!type.isRecord() || !read.add(type)) {
            return;
        }
        io.swagger.v3.oas.annotations.media.Schema named =
                type.getAnnotation(io.swagger.v3.oas.annotations.media.Schema.class);
        String name = named != null && !named.name().isEmpty() ? named.name() : type.getSimpleName();
        for (RecordComponent component : type.getRecordComponents()) {
            if (component.getType() == String.class && component.getAccessor().isAnnotationPresent(NotBlank.class)) {
                found.computeIfAbsent(name, key -> new TreeSet<>()).add(component.getName());
            }
            Class<?> held = component.getType();
            if (List.class.isAssignableFrom(held)
                    && component.getGenericType() instanceof ParameterizedType list
                    && list.getActualTypeArguments()[0] instanceof Class<?> item) {
                held = item;
            }
            notBlank(held, found, read);
        }
    }

    private static Schema<?> property(OpenAPI openApi, String schema, String name) {
        Schema<?> owner = openApi.getComponents().getSchemas().get(schema);
        Schema<?> property = owner == null || owner.getProperties() == null
                ? null
                : owner.getProperties().get(name);
        if (property == null) {
            throw new IllegalStateException("The OpenAPI document has no " + schema + "." + name);
        }
        return property;
    }

    @SuppressWarnings("unchecked")
    private static void closed(Schema<?> schema, List<String> values) {
        ((Schema<String>) schema).setEnum(new ArrayList<>(values));
    }

    /** Whether a schema is of a type, in the 3.0 field springdoc fills or in the 3.1 one. */
    private static boolean is(Schema<?> schema, String type) {
        return schema != null
                && (type.equals(schema.getType())
                        || (schema.getTypes() != null && schema.getTypes().contains(type)));
    }

    /**
     * Each operation's identifier, the same at every start whatever order the controllers are read in: its method's
     * name, and, when another controller has a method of that name, the resource of its own after it, such as
     * {@code getHold} beside {@code getPayout} (springdoc would number them: {@code get_1}, {@code get_2}).
     */
    @Bean
    OperationCustomizer operationIds(@Qualifier("requestMappingHandlerMapping") RequestMappingHandlerMapping mappings) {
        Map<String, Long> controllersByName = mappings.getHandlerMethods().values().stream()
                .map(method -> method.getBeanType().getName() + "#"
                        + method.getMethod().getName())
                .distinct()
                .collect(Collectors.groupingBy(
                        handler -> handler.substring(handler.indexOf('#') + 1), Collectors.counting()));
        return (operation, handlerMethod) -> {
            String name = handlerMethod.getMethod().getName();
            if (controllersByName.getOrDefault(name, 1L) > 1) {
                String resource =
                        handlerMethod.getBeanType().getSimpleName().replaceFirst("(Controller|Endpoints)$", "");
                String capitalized = Character.toUpperCase(name.charAt(0)) + name.substring(1);
                if (resource.endsWith(capitalized)) {
                    // A resource that already ends in the name says it once: withholdingSummary, not
                    // summaryWithholdingSummary.
                    name = Character.toLowerCase(resource.charAt(0)) + resource.substring(1);
                } else {
                    name = name + ("list".equals(name) ? plural(resource) : resource);
                }
            }
            operation.setOperationId(name);
            return operation;
        };
    }

    private static String plural(String noun) {
        if (noun.matches(".*[^aeiou]y")) {
            return noun.substring(0, noun.length() - 1) + "ies";
        }
        return noun.matches(".*(s|x|ch|sh)") ? noun + "es" : noun + "s";
    }

    /**
     * Each operation's credentials and permission: who may call it (a session, an API token, or neither for signing in)
     * and, when it asks for one, the permission, as {@code x-permission}. The description says it in its paragraphs of
     * the reference ({@link #reference()}).
     */
    @Bean
    OperationCustomizer permissions() {
        return (operation, handlerMethod) -> {
            if (handlerMethod.getBeanType() == RailEndpoints.class) {
                return operation;
            }
            if (handlerMethod.getBeanType() == AuthController.class) {
                operation.setSecurity(List.of());
                return operation;
            }
            if (handlerMethod.hasMethodAnnotation(PersonOnly.class)) {
                operation.setSecurity(List.of(new SecurityRequirement().addList(SESSION)));
                operation.addExtension("x-person-only", true);
                return operation;
            }
            RequiresPermission required = handlerMethod.getMethodAnnotation(RequiresPermission.class);
            if (required == null) {
                operation.setSecurity(List.of(
                        new SecurityRequirement().addList(SESSION), new SecurityRequirement().addList(API_TOKEN)));
                return operation;
            }
            Permission permission = required.value();
            operation.addExtension("x-permission", permission.code());
            if (required.also().length > 0) {
                operation.addExtension(
                        "x-also-permissions",
                        Arrays.stream(required.also()).map(Permission::code).toList());
            }
            if (RolePermissions.isPeopleOnly(permission)) {
                operation.setSecurity(List.of(new SecurityRequirement().addList(SESSION)));
                operation.addExtension("x-person-only", true);
            } else {
                operation.setSecurity(List.of(
                        new SecurityRequirement().addList(SESSION), new SecurityRequirement().addList(API_TOKEN)));
            }
            return operation;
        };
    }

    /**
     * The same four paragraphs end every operation's description, in this order and in these words: the permission it
     * asks for, whether it reads an Idempotency-Key, whether it pages, and the problem types of its own. The extensions
     * say the same for programs: {@code x-idempotency}, {@code x-pages} and {@code x-problems}, beside
     * {@code x-permission} and {@code x-person-only}. The reference's pages and their Spanish are written from them, and
     * {@code make lint} fails when a paragraph is not the one its extensions give (ADR 287).
     */
    @Bean
    OperationCustomizer reference() {
        return (operation, handlerMethod) -> {
            String idempotency = idempotency(handlerMethod.getMethodParameters());
            String pages = pages(operation.getParameters());
            ApiProblems problems = handlerMethod.getMethodAnnotation(ApiProblems.class);
            operation.addExtension("x-idempotency", idempotency);
            operation.addExtension("x-pages", pages);
            if (problems != null) {
                operation.addExtension("x-problems", List.of(problems.value()));
            }
            String paragraphs = String.join(
                    "\n\n",
                    permissionParagraph(handlerMethod),
                    switch (idempotency) {
                        case "required" ->
                            "**Idempotency-Key:** required: a request without it is refused, and a"
                                    + " retry with the same key and body is not executed again.";
                        case "optional" ->
                            "**Idempotency-Key:** optional: a retry with the same key and body is not"
                                    + " executed again.";
                        default -> "**Idempotency-Key:** not read.";
                    },
                    switch (pages) {
                        case "cursor" ->
                            "**Pages:** by cursor: `limit` sets the page size, and an answer that has more"
                                    + " carries `nextCursor`, passed back as `cursor` for the next page.";
                        case "before" ->
                            "**Pages:** by number: `limit` sets the page size, and an answer that has more"
                                    + " carries `nextBefore`, passed back as `before` for the next page.";
                        default -> "**Pages:** none.";
                    },
                    problems == null || problems.value().length == 0
                            ? "**Errors:** the common ones (docs/api/reference)."
                            : "**Errors:** " + codeList(problems.value())
                                    + ", and the common ones (docs/api/reference).");
            operation.setDescription(append(operation.getDescription(), paragraphs));
            return operation;
        };
    }

    private static String permissionParagraph(HandlerMethod handlerMethod) {
        if (handlerMethod.getBeanType() == RailEndpoints.class) {
            return "**Permission:** none: the simulated instant-payment rail calls it. Its body is an ISO 20022 message,"
                    + " signed by one of its participants, and so is the answer.";
        }
        if (handlerMethod.getBeanType() == AuthController.class) {
            return "**Permission:** none, and no credential: the panel calls it before a session, to open one or to"
                    + " close it. A write sends the CSRF token of the XSRF-TOKEN cookie (__Host-XSRF-TOKEN over HTTPS) in the"
                    + " X-XSRF-TOKEN header, and only there.";
        }
        if (handlerMethod.hasMethodAnnotation(PersonOnly.class)) {
            return "**Permission:** none, but only a person signed in to the panel calls this; an API token is answered"
                    + " 403 person-required.";
        }
        RequiresPermission required = handlerMethod.getMethodAnnotation(RequiresPermission.class);
        if (required == null) {
            return "**Permission:** none: any member signed in, or any API token of the organization, may call it.";
        }
        String also = required.also().length == 0
                ? ""
                : " Some requests also ask for "
                        + codeList(Arrays.stream(required.also())
                                .map(Permission::code)
                                .toArray(String[]::new))
                        + ".";
        String code = required.value().code();
        return RolePermissions.isPeopleOnly(required.value())
                ? "**Permission:** `" + code + "`, which only a person holds: an API token cannot call this." + also
                : "**Permission:** `" + code + "`. With a session, the member's role grants it; with an API token, its"
                        + " scopes include it and its creator's role grants it." + also;
    }

    private static String idempotency(MethodParameter[] parameters) {
        return Arrays.stream(parameters)
                .filter(parameter -> parameter.getParameterType() == IdempotencyKey.class)
                .findFirst()
                .map(key -> key.hasParameterAnnotation(IdempotencyKey.Required.class) ? "required" : "optional")
                .orElse("none");
    }

    private static String pages(List<Parameter> parameters) {
        if (parameters == null) {
            return "none";
        }
        boolean cursor = parameters.stream().anyMatch(p -> "query".equals(p.getIn()) && "cursor".equals(p.getName()));
        boolean before = parameters.stream().anyMatch(p -> "query".equals(p.getIn()) && "before".equals(p.getName()));
        return cursor ? "cursor" : before ? "before" : "none";
    }

    /** Code spans joined as a sentence says them: {@code `a`}, {@code `a` and `b`}, {@code `a`, `b` and `c`}. */
    private static String codeList(String[] codes) {
        List<String> spans = Arrays.stream(codes).map(code -> "`" + code + "`").toList();
        return spans.size() == 1
                ? spans.getFirst()
                : String.join(", ", spans.subList(0, spans.size() - 1)) + " and " + spans.getLast();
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
                                + "Structured Field string. A key is kept for 24 hours, in the organization (or, when "
                                + "the request creates an organization, for the person): the same caller sending the "
                                + "same operation with the same body again is answered the first response, without a "
                                + "secret it showed once, and nothing is executed; any other request with the key, "
                                + "from another caller, to another operation or with another body, is answered 422 "
                                + "idempotency-key-reused."
                                + (required
                                        ? " Required: a request without it is answered 400 idempotency-key-required."
                                        : ""))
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
