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
# Type check on demand (make typecheck). Everyday builds skip it; the image is the same either way.
ARG TYPECHECK=false
RUN if [ "$TYPECHECK" = "true" ]; then pnpm run typecheck; fi

FROM ${WEB_SERVER_IMAGE} AS runtime
LABEL org.opencontainers.image.title="web" \
      org.opencontainers.image.source="https://github.com/iamcesarcuellar/payments-ledger" \
      org.opencontainers.image.licenses="MIT"
RUN rm -f /etc/nginx/conf.d/default.conf
COPY nginx/nginx.conf /etc/nginx/nginx.conf
COPY --from=build /app/dist/ /usr/share/nginx/html/
USER nginx
EXPOSE 8080
