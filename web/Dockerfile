# The panel: built with Node, served by nginx, which also forwards /api to the API service (and /simulator/api to
# the simulated rail) so that the session cookie travels on the same origin (ADR 187, 188).
# The base images are pinned here, by their tag and their digest, where Dependabot proposes newer ones; compose.yaml
# names the same images for the containers that run them as they are, and make lint checks that both say the same. The
# image keeps from the web server's base only nginx, the libraries it links to and the files that name the distribution:
# no shell, no package manager. Written for BuildKit and the classic builder alike: no cache mounts and no heredocs.

FROM node:26.13.1-alpine3.24@sha256:6bd9ab43c0ec0190ca7b2d193906cb8b7edf6e7f4afa43ddeccd6452710bffb5 AS build
LABEL com.iamcesarcuellar.ledger.stage="build"
WORKDIR /app
# Layer 1: the package manager, pinned to the version declared in package.json.
RUN npm install --global --no-fund --no-audit pnpm@12.23.0
# Layer 2: dependencies, which change only with the lockfile.
COPY package.json pnpm-lock.yaml ./
RUN pnpm install --frozen-lockfile
# The package.json and the licence files of every package the bundle may carry (the production dependencies, as the
# lockfile installs them), which the image keeps beside the bundle: their notices travel with their code, and the
# inventory of components finds each package with its version (ADR 189). The build fails if one is not kept.
RUN pnpm list --prod --depth Infinity --parseable > /tmp/packages \
    && grep '/node_modules/' /tmp/packages > /tmp/production \
    && while read -r folder; do \
        kept="/licenses/${folder#/app/}"; \
        mkdir -p "$kept"; \
        cp "$folder/package.json" "$kept/"; \
        find "$folder" -maxdepth 1 -type f \( -iname 'licen[cs]e*' -o -iname 'copying*' -o -iname 'notice*' \) \
            -exec cp {} "$kept/" \; ; \
    done < /tmp/production \
    && find /licenses -name package.json > /tmp/kept \
    && [ "$(wc -l < /tmp/kept)" -eq "$(wc -l < /tmp/production)" ]
# Layer 3: the application.
COPY index.html vite.config.ts tsconfig.json tsconfig.app.json tsconfig.node.json ./
COPY public/ public/
COPY src/ src/
RUN pnpm run build

FROM nginx:1.30.8-alpine3.24-slim@sha256:e9eaa7298465eab06d618c51556fdcf3fb5061f9ff40bd28ee898fbd7ee7f900 AS web-server

# The root of the image. From the base, as they are in it: nginx, the libraries it links to (musl, zlib, pcre2, OpenSSL's
# libcrypto3 and libssl3) and the files that name the distribution, with the base's package database kept to those
# packages, so that the inventory of components and the audit see what the image carries and nothing else; the links
# that send nginx's logs to the container's output; the users; and /tmp. The build fails if nginx misses a library.
FROM web-server AS root
# Fixes the base does not carry yet (ADR 187): a package at the version that closes a high or critical finding of make
# audit, pinned, until a newer base brings it; make audit checks the date by which each line is reviewed.
# fix: libcrypto3=3.5.10-r0 libssl3=3.5.10-r0 closes CVE-2026-107494 CVE-2026-124709; review by 2027-01-04
RUN apk add --no-cache libcrypto3=3.5.10-r0 libssl3=3.5.10-r0
RUN mkdir -p /rootfs/lib/apk/db /rootfs/etc /rootfs/tmp /rootfs/var/log/nginx \
    && chmod 1777 /rootfs/tmp \
    && apk --no-network info --quiet --contents musl zlib pcre2 libcrypto3 libssl3 nginx alpine-release > /tmp/contents \
    && grep -v '^$' /tmp/contents > /tmp/files \
    && tar -C / -cf /tmp/root.tar -T /tmp/files \
    && tar -C /rootfs -xf /tmp/root.tar \
    && awk -v keep=" musl zlib pcre2 libcrypto3 libssl3 nginx alpine-release " 'BEGIN { RS = ""; ORS = "\n\n" } \
        { for (i = 1; i <= NF; i++) if ($i ~ /^P:/) name = substr($i, 3); if (index(keep, " " name " ")) print }' \
        /lib/apk/db/installed > /rootfs/lib/apk/db/installed \
    && cp -a /var/log/nginx/. /rootfs/var/log/nginx/ \
    && rm -f /rootfs/etc/nginx/conf.d/default.conf /rootfs/usr/share/nginx/html/* \
    && printf 'root:x:0:0:root:/root:/sbin/nologin\nnginx:x:10101:10101:nginx:/var/cache/nginx:/sbin/nologin\n' \
        > /rootfs/etc/passwd \
    && printf 'root:x:0:\nnginx:x:10101:\n' > /rootfs/etc/group \
    && /rootfs/lib/ld-musl-x86_64.so.1 --library-path /rootfs/lib:/rootfs/usr/lib /rootfs/usr/sbin/nginx -v

FROM scratch AS runtime
COPY --from=root /rootfs/ /
COPY nginx/nginx.conf /etc/nginx/nginx.conf
COPY nginx/conf.d/ /etc/nginx/conf.d/
COPY --from=build /licenses/ /usr/share/licenses/web/
COPY --from=build /app/dist/ /usr/share/nginx/html/
# The image's nginx user, by its number, so that the host and any orchestrator resolve it the same (ADR 177); above
# 10000, as the Java images' user, so that it is no user of a host's own table (ADR 188).
USER 10101:10101
EXPOSE 8080
# nginx's own graceful stop: it stops taking connections and finishes the requests in flight.
STOPSIGNAL SIGQUIT
ENTRYPOINT ["/usr/sbin/nginx", "-g", "daemon off;"]

# What the image is and where it comes from (ADR 188): the commit and the version arrive from compose.yaml.
ARG REVISION=unknown
ARG VERSION=unreleased
LABEL org.opencontainers.image.title="web" \
      org.opencontainers.image.description="The operations panel of payments-ledger, a double-entry ledger and payments engine, served by nginx" \
      org.opencontainers.image.source="https://github.com/iamcesarcuellar/payments-ledger" \
      org.opencontainers.image.url="https://github.com/iamcesarcuellar/payments-ledger" \
      org.opencontainers.image.revision="${REVISION}" \
      org.opencontainers.image.version="${VERSION}" \
      org.opencontainers.image.licenses="MIT"
