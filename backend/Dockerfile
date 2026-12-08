# One Dockerfile for the three Java services; SERVICE selects which one ends up in the image (ADR 187, 188).
# The base image is pinned here, by its tag and its digest, where Dependabot proposes a newer one; compose.yaml names
# the same image for the containers that run it as it is, and make lint checks that both say the same. The image keeps
# from that base only the C library and the files that name the distribution, adds the Java runtime the services need
# and the service: no shell, no package manager, no compiler. Written for BuildKit and the classic builder alike: no
# cache mounts and no heredocs.

# The modules of the Java runtime: those jdeps finds in the three services, plus two it cannot see because they are
# looked up when they are needed (jdk.charsets, jdk.zipfs). Building a service that needs another one fails and names it.
ARG JAVA_MODULES=java.base,java.compiler,java.desktop,java.instrument,java.net.http,java.prefs,java.rmi,java.scripting,java.security.jgss,java.security.sasl,java.sql.rowset,jdk.charsets,jdk.jfr,jdk.management,jdk.net,jdk.unsupported,jdk.zipfs

FROM eclipse-temurin:25.0.5.1_2-jdk-alpine-3.24@sha256:22edbb1021420ae6e248519d1af07577742314d67d4c60fcbb2e285b7e47fa78 AS jdk

# The root of the image, the same for the three services. From the base, as they are in it: the C library the Java
# runtime links to (musl) and the files that name the distribution (alpine-release), with the base's package database
# kept to those two packages, so that the inventory of components and the audit see what the image carries and nothing
# else. Then the users, /tmp, and the Java runtime made of the modules above: its launcher only, and the class-data
# archives of the services' JVM (compact object headers) and of the probes' (the defaults). The release file jlink
# writes names the runtime's version and modules; the lines that name the JDK it was linked from (who builds it, its
# full version and its sources) are added to it, for the inventory of components (ADR 189).
FROM jdk AS root
ARG JAVA_MODULES
RUN mkdir -p /rootfs/lib/apk/db /rootfs/etc /rootfs/tmp /rootfs/opt/java \
    && chmod 1777 /rootfs/tmp \
    && apk --no-network info --quiet --contents musl alpine-release > /tmp/contents \
    && grep -v '^$' /tmp/contents > /tmp/files \
    && tar -C / -cf /tmp/root.tar -T /tmp/files \
    && tar -C /rootfs -xf /tmp/root.tar \
    && awk -v keep=" musl alpine-release " 'BEGIN { RS = ""; ORS = "\n\n" } \
        { for (i = 1; i <= NF; i++) if ($i ~ /^P:/) name = substr($i, 3); if (index(keep, " " name " ")) print }' \
        /lib/apk/db/installed > /rootfs/lib/apk/db/installed \
    && printf 'root:x:0:0:root:/root:/sbin/nologin\napp:x:10001:10001:app:/home/app:/sbin/nologin\n' > /rootfs/etc/passwd \
    && printf 'root:x:0:\napp:x:10001:\n' > /rootfs/etc/group \
    && jlink --add-modules "$JAVA_MODULES" --no-header-files --no-man-pages --output /rootfs/opt/java/openjdk \
    && grep -E '^(IMPLEMENTOR|IMPLEMENTOR_VERSION|JAVA_RUNTIME_VERSION|SEMANTIC_VERSION|SOURCE_REPO|BUILD_SOURCE)=' \
        /opt/java/openjdk/release >> /rootfs/opt/java/openjdk/release \
    && find /rootfs/opt/java/openjdk/bin -type f ! -name java -delete \
    && /rootfs/opt/java/openjdk/bin/java -Xshare:dump > /dev/null \
    && /rootfs/opt/java/openjdk/bin/java -XX:+UseCompactObjectHeaders -Xshare:dump > /dev/null

FROM jdk AS build
LABEL com.iamcesarcuellar.ledger.stage="build"
WORKDIR /workspace
# Where the wrapper downloads Maven from, and Maven the dependencies: Maven's public repository when empty, or the
# public mirror of it that compose passes (the CI's, ADR 150): MVNW_REPOURL for the wrapper, and MAVEN_ARGS naming the
# settings of that mirror (.mvn/central-mirror.xml) for Maven. The wrapper checks its download against the checksum its
# properties pin.
ARG MVNW_REPOURL
ARG MAVEN_ARGS

# Layer 1: the Maven wrapper and the Maven distribution it downloads, tried again with growing waits, since the wrapper
# does not try again on its own (Maven does, for every dependency).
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

# Layer 3: the sources, compiled once for all three services, and the layers of their jars (layers.xml).
COPY layers.xml ./
COPY common/ common/
COPY domain/ domain/
COPY services/ services/
RUN ./mvnw --batch-mode --no-transfer-progress --quiet -DskipTests package

# Layer 4: the selected service, split into its layers; the two tools its container runs with the same Java runtime
# (the probe of compose's health check and the client of the worker's operations, ADR 188); and the check that the
# runtime above has every module the service uses.
ARG SERVICE
ARG JAVA_MODULES
RUN cp "services/${SERVICE}/target/${SERVICE}.jar" /tmp/app.jar \
    && java -Djarmode=tools -jar /tmp/app.jar extract --layers --destination /extracted \
    && mkdir -p /extracted/dependencies/lib /extracted/spring-boot-loader /extracted/snapshot-dependencies/lib \
        /extracted/application/lib /extracted/tools/com/iamcesarcuellar/ledger/common \
    && cp -R common/target/classes/com/iamcesarcuellar/ledger/common/container \
        /extracted/tools/com/iamcesarcuellar/ledger/common/ \
    && { jdeps --ignore-missing-deps -q --recursive --multi-release 25 --print-module-deps \
        --class-path '/extracted/dependencies/lib/*:/extracted/snapshot-dependencies/lib/*:/extracted/application/lib/*' \
        /extracted/application/app.jar > /tmp/modules.csv || { cat /tmp/modules.csv >&2; exit 1; }; } \
    && tr ',' '\n' < /tmp/modules.csv > /tmp/modules \
    && echo "$JAVA_MODULES" > /tmp/runtime.csv \
    && tr ',' '\n' < /tmp/runtime.csv > /tmp/runtime \
    && if grep -vxF -f /tmp/runtime /tmp/modules > /tmp/missing; then \
        echo "The Java runtime lacks modules ${SERVICE} uses; add them to JAVA_MODULES:" >&2; cat /tmp/missing >&2; exit 1; \
    fi

FROM scratch AS runtime
COPY --from=root /rootfs/ /
ENV JAVA_HOME=/opt/java/openjdk \
    PATH=/opt/java/openjdk/bin \
    LANG=en_US.UTF-8 \
    LANGUAGE=en_US:en \
    LC_ALL=en_US.UTF-8
WORKDIR /app
# The layers of the service, from the one that changes least to the one that changes with every commit.
COPY --from=build /extracted/dependencies/ ./
COPY --from=build /extracted/spring-boot-loader/ ./
COPY --from=build /extracted/snapshot-dependencies/ ./
COPY --from=build /extracted/tools/ ./tools/
COPY --from=build /extracted/application/ ./
# The image's own user, by its number, so that the host and any orchestrator resolve it the same (ADR 177).
USER 10001:10001
EXPOSE 8080
# The heap follows the memory limit of the container: 35 % of it at most (ADR 261). The rest is left for metaspace,
# compiled code, threads and buffers, which under a sustained load take more than the heap in the API, and for the small
# JVMs the container runs beside the service: its health check and, in the worker, its operations. The JVM is the
# container's first process: the stop signal reaches it, and Spring Boot stops taking requests, finishes those in flight
# and closes (server.shutdown: graceful).
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=35", "-XX:InitialRAMPercentage=25", "-XX:+UseCompactObjectHeaders", \
    "-XX:+ExitOnOutOfMemoryError", "-Duser.timezone=UTC", "-jar", "/app/app.jar"]

# What the image is and where it comes from (ADR 188): the commit and the version arrive from compose.yaml.
ARG SERVICE
ARG REVISION=unknown
ARG VERSION=unreleased
# The commit is also the version the service reports in its signals (service.version, ADR 232), which tells the two
# versions apart while both run during a change of version.
ENV LEDGER_REVISION=${REVISION}
LABEL org.opencontainers.image.title="${SERVICE}" \
      org.opencontainers.image.description="The ${SERVICE} service of payments-ledger, a double-entry ledger and payments engine" \
      org.opencontainers.image.source="https://github.com/iamcesarcuellar/payments-ledger" \
      org.opencontainers.image.url="https://github.com/iamcesarcuellar/payments-ledger" \
      org.opencontainers.image.revision="${REVISION}" \
      org.opencontainers.image.version="${VERSION}" \
      org.opencontainers.image.licenses="MIT"
