# OpenTofu, which validates a copy of the local environment's Terraform (make lint, ADR 197): its program copied from
# the minimal image its project publishes, pinned by its digest in compose.yaml, the way its documentation asks since
# version 1.10 (its images are no longer run as they are). Never part of a service: one static program and the
# certificates of the authorities it downloads the providers with, run as the host's user over a copy in the build
# folder. BASE_IMAGE is the pinned Node image of compose.yaml, used only for its certificates.
ARG BASE_IMAGE
ARG OPENTOFU_IMAGE

FROM ${OPENTOFU_IMAGE} AS opentofu

FROM ${BASE_IMAGE} AS certificates
RUN mkdir -p /rootfs/etc/ssl/certs /rootfs/tmp \
    && chmod 1777 /rootfs/tmp \
    && cp /etc/ssl/certs/ca-certificates.crt /rootfs/etc/ssl/certs/ca-certificates.crt

FROM scratch
LABEL com.iamcesarcuellar.ledger.stage="tools"
COPY --from=certificates /rootfs/ /
COPY --from=opentofu /usr/local/bin/tofu /usr/local/bin/tofu
COPY opentofu.rc /etc/opentofu.rc
ENV HOME=/tmp \
    TF_CLI_CONFIG_FILE=/etc/opentofu.rc \
    TF_IN_AUTOMATION=true \
    CHECKPOINT_DISABLE=1
ENTRYPOINT ["/usr/local/bin/tofu"]
