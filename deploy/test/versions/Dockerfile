# The versions the rehearsal of the changes of version builds and removes (make test-versions, ADR 233): this machine's
# API image as it is, with an agent that only rides on Java's class path. The agent brings the fault the version breaks
# with, which the local environment alone lets switch on (fault/), and the version's migration of its own, if any
# (expand.sql, contract.sql or broken.sql, numbered after the repository's last). Only the rehearsal builds it, under a tag that says
# so, and it removes it at its end; no release builds it and nothing publishes it.
# The JDK is compose.yaml's, as x-base-images pins it (the service rehearsal-version passes it).
ARG BASE_IMAGE=payments-ledger-api:latest
ARG JDK_IMAGE

FROM ${BASE_IMAGE} AS base

FROM ${JDK_IMAGE} AS fault
ARG MIGRATION=none
ARG LAST_MIGRATION=0
COPY --from=base /app/ /app/
COPY fault/ /fault/src/
COPY AutoConfiguration.imports MANIFEST.MF expand.sql contract.sql broken.sql /fault/
# Compiled against the service's own libraries, every warning an error; then the jar of the agent.
RUN javac -Xlint:all -Werror -proc:none --release 25 -cp '/app/lib/*:/app/app.jar' -d /fault/classes \
      /fault/src/com/iamcesarcuellar/rehearsal/FaultAgent.java \
      /fault/src/com/iamcesarcuellar/rehearsal/FaultConfiguration.java \
    && mkdir -p /fault/classes/META-INF/spring /fault/classes/db/migration \
    && cp /fault/AutoConfiguration.imports \
      /fault/classes/META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports \
    && if [ "$MIGRATION" != none ]; then \
      cp "/fault/$MIGRATION.sql" "/fault/classes/db/migration/V${LAST_MIGRATION}_1__rehearsal_${MIGRATION}.sql"; fi \
    && jar --create --file /fault/fault.jar --manifest /fault/MANIFEST.MF -C /fault/classes .

FROM base
ARG FAULT=none
ARG REVISION=rehearsal
# The image says what it is: a rehearsal's version, of the revision it was built from, not the base it copies.
LABEL org.opencontainers.image.revision="${REVISION}" \
      com.iamcesarcuellar.ledger.stage="rehearsal"
COPY --from=fault /fault/fault.jar /rehearsal/fault.jar
# Every Java program of the image takes the agent: the service, and the migration job that runs the version's migration.
ENV JAVA_TOOL_OPTIONS=-javaagent:/rehearsal/fault.jar \
    LEDGER_REHEARSAL_FAULT=${FAULT} \
    LEDGER_REVISION=${REVISION}
