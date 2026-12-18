FROM node:24.17.0-bookworm-slim AS build
WORKDIR /work/server
COPY server/package.json server/package-lock.json ./
RUN npm ci
COPY server/src/messaging/package.json server/src/messaging/package-lock.json ./src/messaging/
RUN npm ci --omit=dev --prefix src/messaging
COPY server/tsconfig.json server/schema.sql ./
COPY server/scripts/package-runtime.mjs ./scripts/
COPY server/src ./src
COPY scripts/db/migrate.ts scripts/db/package.json /work/scripts/db/
COPY contracts/common/schema.json /work/contracts/common/
COPY contracts/domain/routes.json contracts/domain/schema.json /work/contracts/domain/
COPY contracts/messaging/openapi.json /work/contracts/messaging/
RUN npm run build && npm prune --omit=dev

FROM node:24.17.0-bookworm-slim
ENV NODE_ENV=production HOST=0.0.0.0 PORT=3101
WORKDIR /work/server
COPY --from=build --chown=node:node /work/server/node_modules ./node_modules
COPY --from=build --chown=node:node /work/server/dist ./dist
COPY --from=build --chown=node:node /work/server/src/messaging/node_modules ./dist/server/src/messaging/node_modules
COPY --chown=node:node server/package.json ./
USER node
EXPOSE 3101
CMD ["node", "dist/server/src/bootstrap/main.js"]
