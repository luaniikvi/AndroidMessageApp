# Single container for the whole backend: PostgreSQL + Node server.
#
# The image is based on `postgres:17.7-alpine`, not on a node image, for one
# hard reason: the existing data directory at
# /var/lib/docker/volumes/chianv-n1_n1-postgres/_data was initialised by
# PostgreSQL 17.7 built for `x86_64-pc-linux-musl` with `datcollate=en_US.utf8`.
# PostgreSQL refuses to start against a data directory created by a different
# build, so the database binary and its libc must stay exactly as they are.
# Node is installed from Alpine packages into this same image instead of
# building on `node:alpine`, which keeps the data directory readable.
#
# Layout inside the image:
#   /work/server        compiled server (dist + production node_modules)
#   /work/server/migrations  SQL migrations, applied by the entrypoint
#   /work/adapters      reset-delivery.mjs + fcm-token-provider.mjs
#   /work/secrets       fcm-service-account.json (mounted, not baked in)
#   /var/lib/postgresql/data  the PostgreSQL data directory (volume)

FROM node:24-alpine AS build
WORKDIR /work/server

# Only lockfiles first so a source edit does not invalidate the npm layer.
COPY server/package.json server/package-lock.json ./
RUN npm ci

COPY server/src/messaging/package.json server/src/messaging/package-lock.json ./src/messaging/
RUN npm ci --omit=dev --prefix src/messaging

COPY server/tsconfig.json ./
COPY server/scripts ./scripts
COPY server/src ./src
COPY scripts/db /work/scripts/db
COPY contracts /work/contracts
RUN npm run build && npm prune --omit=dev


FROM postgres:17.7-alpine

# Node runs the compiled server; tini reaps zombies and forwards SIGTERM so the
# server's own graceful shutdown (SIGTERM handler in runtime.ts) still runs when
# `docker stop` is issued.
RUN apk add --no-cache nodejs tini

ENV NODE_ENV=production \
    HOST=0.0.0.0 \
    PORT=3101 \
    PGDATA=/var/lib/postgresql/data

WORKDIR /work

COPY --from=build --chown=70:70 /work/server/node_modules /work/server/node_modules
COPY --from=build --chown=70:70 /work/server/dist /work/server/dist
# The messaging sub-package has its own dependency tree (fastify plugins). Node
# resolves it from the importing file's directory, so it has to sit next to the
# compiled `dist/server/src/messaging/index.mjs`, not only at the root.
COPY --from=build --chown=70:70 /work/server/src/messaging/node_modules /work/server/dist/server/src/messaging/node_modules
COPY --from=build --chown=70:70 /work/server/package.json /work/server/package.json
COPY --chown=70:70 server/migrations /work/server/migrations
COPY --chown=70:70 ops/reset-delivery.mjs ops/fcm-token-provider.mjs /work/adapters/
COPY --chown=70:70 infra/app/entrypoint.sh infra/app/migrate.mjs /work/

RUN chmod +x /work/entrypoint.sh \
    && sed -i 's/\r$//' /work/entrypoint.sh /work/migrate.mjs

EXPOSE 3101

# The health check hits the server's own readiness route, which only answers
# after the database connection and migrations succeeded.
HEALTHCHECK --interval=10s --timeout=5s --start-period=60s --retries=6 \
  CMD node -e "fetch('http://127.0.0.1:'+(process.env.PORT||3101)+'/ready').then(r=>process.exit(r.ok?0:1)).catch(()=>process.exit(1))"

ENTRYPOINT ["/sbin/tini", "--", "/work/entrypoint.sh"]
