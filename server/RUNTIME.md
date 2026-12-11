# Backend runtime

From `server/`, install both dependency trees with `npm run deps:ci`
(equivalent to `npm ci` followed by `npm ci --prefix src/messaging`). Use Node 24.x.

Run `npm run check:backend` for the complete offline + PostgreSQL gate.
See [CHECKS.md](CHECKS.md) for database setup and individual checks.

`npm run dev`, `npm start` (after `npm run build`), the compatibility
`src/bootstrap/server.ts` entrypoint and the Docker image all start N1 + N2.
`npm run dev:n1` and `npm run start:n1` explicitly select domain-only mode;
messaging-dependent writes then fail visibly without a configured N2 factory.
All process entrypoints share database readiness, call timeout sweep and
SIGINT/SIGTERM cleanup. Shutdown drains the active sweep before closing resources.

Provide `DATABASE_URL` and an `ACCESS_TOKEN_SECRET` of at least 32 bytes through
the environment. Apply migrations first (`npm run db:migrate`). Local commands
can load the existing env file through Node's `--env-file`, for example:

```powershell
node --env-file=../infra/n1.local.env --import tsx src/bootstrap/main.ts
npm run build
node --env-file=../infra/n1.local.env dist/server/src/bootstrap/main.js
```

The build preserves MJS, Node type-stripped messaging TS, contracts and their
relative imports under `dist/`. A standalone runtime needs `dist/server/src`,
`dist/contracts`, the root package manifests and production dependencies installed
at the root and at `dist/server/src/messaging`. Docker performs these steps and
includes migrations. Do not copy development `node_modules` into the image.

With `TEST_DATABASE_URL` pointing only to `chianv_n1_test` or
`chianv_server_test`, run `npm run test:artifact`. It creates its own database,
stages runtime-only files and production dependencies outside the checkout,
then checks the default entrypoint, auth, messages, Socket.IO and shutdown.
Offline lifecycle tests: `npm run test:runtime`.

For Docker, build from the repository root:

```powershell
docker build -t android-message-runtime:test -f server/Dockerfile .
cd server
npm run test:docker
```

The Docker test requires the same guarded test DB URL on localhost, reachable
from Docker through `host.docker.internal` (Linux host gateway is added by the
test). Set `RUNTIME_DOCKER_IMAGE` to test a different prebuilt tag. It starts the
image's actual default CMD, verifies auth/messages/Socket.IO, sends SIGTERM and
requires exit 0. It removes only its own container and generated database.

Push defaults to disabled. Configure the production FCM token-provider module
as described in [PUSH.md](PUSH.md); it is mounted separately from the runtime
artifact. Password-reset delivery also requires its own provider adapter. These
runtime checks do not establish delivery through real FCM or email providers.
