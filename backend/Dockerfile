# One Dockerfile for the three Java services; SERVICE selects which one ends up in the image.
# Written for the classic builder as well as BuildKit: no cache mounts, no heredocs.
# The base images arrive as build arguments from compose.yaml, where their tags are pinned.
ARG JDK_IMAGE
ARG JRE_IMAGE

FROM ${JDK_IMAGE} AS build
LABEL com.iamcesarcuellar.ledger.stage="build"
WORKDIR /workspace

# Layer 1: the Maven wrapper and the Maven distribution it downloads. The download is tried again with growing waits:
# Maven's public repository refuses a busy address for a while (429), as the CI's sometimes are, and the wrapper does
# not try again on its own, while Maven does for every dependency.
COPY mvnw ./
COPY .mvn/ .mvn/
RUN for wait in 10 30 90; do ./mvnw --version --batch-mode && exit 0; sleep "$wait"; done; ./mvnw --version --batch-mode

# Layer 2: every dependency and plugin, resolved by packaging the module skeleton (build descriptors only).
# It changes only when a pom.xml changes.
COPY pom.xml ./
COPY common/pom.xml common/
COPY domain/identity/pom.xml domain/identity/
COPY domain/accounts/pom.xml domain/accounts/
COPY domain/ledger/pom.xml domain/ledger/
COPY domain/payments/pom.xml domain/payments/
COPY domain/payouts/pom.xml domain/payouts/
COPY domain/pricing/pom.xml domain/pricing/
COPY domain/reconciliation/pom.xml domain/reconciliation/
COPY domain/webhooks/pom.xml domain/webhooks/
COPY services/ledger-api/pom.xml services/ledger-api/
COPY services/ledger-worker/pom.xml services/ledger-worker/
COPY services/rail-simulator/pom.xml services/rail-simulator/
RUN ./mvnw --batch-mode --no-transfer-progress --quiet -DskipTests -Dspring-boot.repackage.skip=true package \
    && rm -rf common/target domain/*/target services/*/target

# Layer 3: the sources, compiled once for all three services.
COPY common/ common/
COPY domain/ domain/
COPY services/ services/
RUN ./mvnw --batch-mode --no-transfer-progress --quiet -DskipTests package

# Layer 4: the selected service, split into Spring Boot layers so that dependencies rarely change.
ARG SERVICE
RUN cp "services/${SERVICE}/target/${SERVICE}.jar" /tmp/app.jar \
    && java -Djarmode=tools -jar /tmp/app.jar extract --layers --destination /extracted \
    && mkdir -p /extracted/dependencies /extracted/spring-boot-loader /extracted/snapshot-dependencies /extracted/application

FROM ${JRE_IMAGE} AS runtime
ARG SERVICE
LABEL org.opencontainers.image.title="${SERVICE}" \
      org.opencontainers.image.source="https://github.com/iamcesarcuellar/payments-ledger" \
      org.opencontainers.image.licenses="MIT"
# The base image's packages, brought to the fixes Alpine has published since the image was built (make audit, ADR 150).
RUN apk upgrade --no-cache \
    && addgroup -S -g 10001 app && adduser -S -D -H -u 10001 -G app app
WORKDIR /app
COPY --from=build /extracted/dependencies/ ./
COPY --from=build /extracted/spring-boot-loader/ ./
COPY --from=build /extracted/snapshot-dependencies/ ./
COPY --from=build /extracted/application/ ./
USER 10001:10001
EXPOSE 8080
ENV JAVA_OPTS=""
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/app.jar"]
