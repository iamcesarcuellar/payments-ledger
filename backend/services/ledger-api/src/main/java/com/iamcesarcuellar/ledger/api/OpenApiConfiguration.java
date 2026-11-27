package com.iamcesarcuellar.ledger.api;

import com.iamcesarcuellar.ledger.common.idempotency.IdempotencyKey;
import com.iamcesarcuellar.ledger.identity.ActiveOrganization;
import com.iamcesarcuellar.ledger.identity.web.ActiveOrganizationArgumentResolver;
import com.iamcesarcuellar.ledger.payments.rail.simulator.RailSignatures;
import com.iamcesarcuellar.ledger.payments.web.RailEndpoints;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.headers.Header;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import io.swagger.v3.oas.models.media.BooleanSchema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.media.UUIDSchema;
import io.swagger.v3.oas.models.parameters.HeaderParameter;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import java.util.Arrays;
import org.springdoc.core.customizers.OperationCustomizer;
import org.springframework.core.MethodParameter;
import org.springdoc.core.utils.SpringDocUtils;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The OpenAPI document, generated from the controllers and served at /api/v1/openapi. */
@Configuration(proxyBeanMethods = false)
public class OpenApiConfiguration {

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
                                + "once and in no particular order. Errors follow RFC 9457. "
                                + "Organization data is scoped by the Organization-Id header. Amounts are JSON "
                                + "integers of each currency's minor unit; rates are JSON integers in thousandths of a "
                                + "percent (1200 is 1.2 %). Writes that record money movements "
                                + "require an Idempotency-Key header; other creations accept one.")
                        .license(new License().name("MIT").url("https://opensource.org/license/mit")))
                .components(new Components()
                        .addSecuritySchemes("session", new SecurityScheme()
                                .type(SecurityScheme.Type.APIKEY)
                                .in(SecurityScheme.In.COOKIE)
                                .name("ledger_session"))
                        .addSecuritySchemes("railSignature", new SecurityScheme()
                                .type(SecurityScheme.Type.APIKEY)
                                .in(SecurityScheme.In.HEADER)
                                .name(RailSignatures.SIGNATURE_HEADER)
                                .description("Only for /rail: a participant's signature of each message (ADR 42).")))
                .addSecurityItem(new SecurityRequirement().addList("session"));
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
            operation.addParametersItem(new HeaderParameter().name(RailSignatures.PARTICIPANT_HEADER).required(true)
                    .description("The participant of the ledger the message is for: six digits.")
                    .schema(new StringSchema().pattern("^[0-9]{6}$")));
            operation.addParametersItem(new HeaderParameter().name(RailSignatures.TIMESTAMP_HEADER).required(true)
                    .description("When the message was signed, in Unix seconds; refused outside a window of 30 seconds.")
                    .schema(new StringSchema().pattern("^[0-9]{1,12}$")));
            operation.addParametersItem(new HeaderParameter().name(RailSignatures.SIGNATURE_HEADER).required(true)
                    .description("v1= and the URL-safe Base64 of HMAC-SHA256, with the participant's shared secret, over "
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
                        .required(true)
                        .description("The organization the request acts on; the caller must be a member.")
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
                                + "request answers 422 idempotency-key-reused. Keys are honoured for 24 hours."
                                + (required ? " Required: this operation records money movements." : ""))
                        .schema(new StringSchema().pattern("^\"?[A-Za-z0-9._:-]{8,128}\"?$")));
                if (operation.getResponses() != null) {
                    operation.getResponses().forEach((status, response) -> {
                        if (status.startsWith("2")) {
                            response.addHeaderObject(IdempotencyKey.REPLAYED_HEADER, new Header()
                                    .description("true when this answer repeats the stored response of an earlier "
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
