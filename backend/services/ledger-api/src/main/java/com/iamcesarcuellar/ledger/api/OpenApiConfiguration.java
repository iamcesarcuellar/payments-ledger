package com.iamcesarcuellar.ledger.api;

import com.iamcesarcuellar.ledger.common.idempotency.IdempotencyKey;
import com.iamcesarcuellar.ledger.identity.ActiveOrganization;
import com.iamcesarcuellar.ledger.identity.web.ActiveOrganizationArgumentResolver;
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
                        .description("Double-entry ledger and payments engine. Errors follow RFC 9457. "
                                + "Organization data is scoped by the Organization-Id header. Amounts are JSON "
                                + "integers of each currency's minor unit. Writes that record money movements "
                                + "require an Idempotency-Key header; other creations accept one.")
                        .license(new License().name("MIT").url("https://opensource.org/license/mit")))
                .components(new Components().addSecuritySchemes("session", new SecurityScheme()
                        .type(SecurityScheme.Type.APIKEY)
                        .in(SecurityScheme.In.COOKIE)
                        .name("ledger_session")))
                .addSecurityItem(new SecurityRequirement().addList("session"));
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
