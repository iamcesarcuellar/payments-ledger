# The tools of the chart's checks (make lint, ADR 193): Helm, and the plugin that runs the chart's own tests of its
# templates, from the archives their projects publish, each checked against the checksum published with it; the build
# fails on any other. Never part of a service: two static programs, the plugin's manifest and their licences, run as
# the host's user over the repository mounted read-only, with no network. BASE_IMAGE is the pinned Node image of
# compose.yaml, used only to download and unpack the archives. A new version changes its URL and its checksum here.
ARG BASE_IMAGE

FROM ${BASE_IMAGE} AS unpack
WORKDIR /archives
RUN wget -q -O helm.tar.gz https://get.helm.sh/helm-v4.3.2-linux-amd64.tar.gz \
    && wget -q -O helm-unittest.tgz \
        https://github.com/helm-unittest/helm-unittest/releases/download/v1.3.0/helm-unittest-linux-amd64-1.3.0.tgz \
    && printf '%s  %s\n' \
        d1c0278d46beab79582d7e50f5b3dc206944ba8e577cde618513fd07daa53983 helm.tar.gz \
        086174ce86e866266a70d1144764a8eac7dc04b9825141df09df0900773b040a helm-unittest.tgz > checksums \
    && sha256sum -c checksums \
    && mkdir -p /rootfs/usr/local/bin /rootfs/helm/plugins/unittest /rootfs/usr/share/licenses/helm /rootfs/tmp /unpacked \
    && chmod 1777 /rootfs/tmp \
    && tar -xzf helm.tar.gz -C /unpacked linux-amd64/helm linux-amd64/LICENSE \
    && cp /unpacked/linux-amd64/helm /rootfs/usr/local/bin/helm \
    && cp /unpacked/linux-amd64/LICENSE /rootfs/usr/share/licenses/helm/LICENSE \
    && tar -xzf helm-unittest.tgz -C /rootfs/helm/plugins/unittest untt-linux-amd64 plugin.yaml LICENSE

FROM scratch
LABEL com.iamcesarcuellar.ledger.stage="tools"
COPY --from=unpack /rootfs/ /
# Helm keeps its caches and settings in the temporary space; it finds the plugin in the image.
ENV HELM_PLUGINS=/helm/plugins \
    HELM_CACHE_HOME=/tmp/helm/cache \
    HELM_CONFIG_HOME=/tmp/helm/config \
    HELM_DATA_HOME=/tmp/helm/data
ENTRYPOINT ["/usr/local/bin/helm"]
