# The panel: built with Node, served by nginx, which also forwards /api to the API service (and /simulator/api to
# the simulated rail) so that the session cookie travels on the same origin. Works with the classic builder and
# with BuildKit.
ARG NODE_IMAGE
ARG WEB_SERVER_IMAGE

FROM ${NODE_IMAGE} AS build
LABEL com.iamcesarcuellar.ledger.stage="build"
WORKDIR /app
# Layer 1: the package manager, pinned to the version declared in package.json.
RUN npm install --global --no-fund --no-audit pnpm@12.23.0
# Layer 2: dependencies, which change only with the lockfile.
COPY package.json pnpm-lock.yaml ./
RUN pnpm install --frozen-lockfile
# Layer 3: the application.
COPY index.html vite.config.ts tsconfig.json tsconfig.app.json tsconfig.node.json ./
COPY public/ public/
COPY src/ src/
RUN pnpm run build

FROM ${WEB_SERVER_IMAGE} AS runtime
LABEL org.opencontainers.image.title="web" \
      org.opencontainers.image.source="https://github.com/iamcesarcuellar/payments-ledger" \
      org.opencontainers.image.licenses="MIT"
# The base image's packages, brought to the fixes Alpine has published since the image was built (make audit, ADR 150).
RUN apk upgrade --no-cache \
    && rm -f /etc/nginx/conf.d/default.conf
COPY nginx/nginx.conf /etc/nginx/nginx.conf
COPY --from=build /app/dist/ /usr/share/nginx/html/
# The image's nginx user, by its number, so that the host and any orchestrator resolve it the same.
USER 101:101
EXPOSE 8080
