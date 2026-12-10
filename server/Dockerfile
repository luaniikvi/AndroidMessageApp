FROM node:24.17.0-bookworm-slim AS build
WORKDIR /work/server
COPY server/package.json server/package-lock.json ./
RUN npm ci
COPY server/tsconfig.json ./
COPY server/src ./src
COPY scripts/db /work/scripts/db
RUN npm run build && npm prune --omit=dev

FROM node:24.17.0-bookworm-slim
ENV NODE_ENV=production HOST=0.0.0.0 PORT=3101
WORKDIR /work/server
COPY --from=build --chown=node:node /work/server/node_modules ./node_modules
COPY --from=build --chown=node:node /work/server/dist ./dist
COPY --chown=node:node server/package.json ./
COPY --chown=node:node server/migrations ./migrations
COPY --chown=node:node contracts/common /work/contracts/common
COPY --chown=node:node contracts/domain /work/contracts/domain
USER node
EXPOSE 3101
CMD ["node", "dist/server/src/bootstrap/main.js"]
