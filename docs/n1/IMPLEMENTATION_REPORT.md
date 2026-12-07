# Báo cáo triển khai thực tế — N1 Mốc 0

Ngày 07/12/2026. Đây là bàn giao foundation/contract/stub N1; chưa kết thúc baseline chung của nhóm và chưa triển khai Mốc 1–4. Không tuyên bố hoàn thành app nhắn tin hoặc gọi Internet.

## Tài liệu và kiểm tra ban đầu

Đã đọc từ đầu đến cuối ba file `docs/n1/input/Danh_sach_tinh_nang_app_nhan_tin.md`, `Hop_dong_tich_hop_v1.md`, `Phan_cong_code_app_va_server_5_nguoi.md`, gồm ownership/API/DTO/event/database/migration/CI/Git/calls. Không sửa hoặc stage đầu vào.

Git root đúng C:/Users/SUGARLAP/Desktop/chatApp (Git Bash biểu diễn /c/Users/...), branch akhoa, origin SSH github.com:luaniikvi/AndroidMessageApp.git. Lệnh rev-parse/branch/status/remote/fetch/log/tag đã chạy; origin/main ban đầu 6e34d01; merge báo Already up to date. Chỉ input untracked trước khi triển khai; không thấy AGENTS.md ở repo/ancestor được kiểm tra. Chưa có baseline-v1.

Repo trước: Android Java/XML app ở root, Gradle Kotlin DSL, Room/repository/activity; không có server/contracts/infra/scripts/CI/ownership. Repo sau: thêm N1 server TypeScript, SQL migrations, contract artifacts/fixtures, infrastructure và docs. Không chỉnh Android, .gitignore, N2 implementation hoặc ba input.

## Phần đã triển khai

- Bootstrap/composition root, config, health/ready, request validation, success/error envelope, global rate limit, graceful shutdown; Docker image non-root.
- JWT HS256 xác minh issuer/audience/expiry/session user; PgSessionLookup kiểm tra DB session còn hiệu lực. Helper scrypt, random opaque tokens và hash refresh/reset. Chưa có HTTP cấp/rotate/reset session nghiệp vụ.
- Pool, transaction abstraction, rollback/afterCommit; runner discovery hai namespace, graph/checksum/ledger/advisory lock/transaction.
- Bốn migration D_0001…D_0004, 16 bảng domain; schema/check/unique/FK và indexes. Chưa có bảng messaging.
- AccessPort thực: membership/role/block/privacy; DomainPort facade đề xuất cần review. Typed DTO/ports và N2 factory DI; export cố định sáu module và CallSignaling stub fail closed.
- OpenAPI 3.1/JSON Schema, manifest 46 operations domain+calls, HTTP success/error/null fixture, scenario users/member/poll/call/event và error codes. Provider chứng minh response stub/auth/validation, không chứng minh success nghiệp vụ.
- Demo seed idempotent bốn account/DIRECT/nhóm/poll; test host riêng và fake N2 chỉ trong tests. CI và ownership từ base được khai báo, không tự override bootstrap rules.
- Docker PostgreSQL riêng và TURN configuration mẫu. Tài liệu tiếng Việt, ERD, hướng dẫn đọc source/API/test/integration.

## API đã hoàn thành đến đâu

`GET /health` và `GET /ready` thực sự chạy. 46 API N1 ở contract mục 3/9 đã đăng ký route/schema/auth/fixture, **handler nghiệp vụ là stub 503**. Public auth request sai 422; protected thiếu token 401; session revoked 401; body hợp lệ/đã auth 503. Không có login/register/direct/group/poll/calls success thật qua HTTP ở Mốc 0. Xem API_GUIDE và x-implementation trong OpenAPI.

## Kiểm thử và giới hạn bằng chứng

| Check | Kết quả thực tế |
|---|---|
| npm ci | PASS; audited 168 packages, 0 vulnerabilities tại thời điểm chạy |
| npm run lint/typecheck/build | PASS |
| npm run test:domain | PASS: 56 tests, không skip; gồm 46 provider stub subtests |
| npm run test:integration | PASS: PostgreSQL thật, 1 integration scenario |
| npm run test:migrations | PASS: 2 scenarios gồm runner đồng thời/constraint và upgrade main |
| CLI db:migrate, db:seed hai lần | PASS trên DB N1 dev riêng; không overwrite password seed cũ |
| Docker build/Compose server + HTTP | PASS: build non-root image; health/ready HTTP; migration CLI trong production container |
| N2 messaging/smoke/contract tools | BLOCKED: implementation/file chưa có; không phải PASS |
| Ownership dùng base main | BLOCKED: chưa có .ownership.yml ở base; cần team bootstrap review |
| Required checks trên GitHub | Chưa xác minh xanh toàn bộ; CI có dependency N2 còn thiếu |
| Android/device/FCM/WebRTC/TURN Internet | NOT RUN, thuộc mốc/thành viên tương ứng |

Main chưa có migration nên upgrade test đọc tập migration thật từ Git với số lượng 0, tạo sentinel dữ liệu public, migrate PR và kiểm tra sentinel giữ nguyên. Chưa có release domain cũ để chứng minh upgrade dữ liệu domain. Các unique tests chứng minh constraint, chưa thay thế idempotency/poll concurrency/call lifecycle tests của service tương lai.

Khi kiểm tra entry N2 phát hiện Node --test có thể exit 0 với glob không khớp và 0 test. Đã thêm runner foundation bắt buộc có file, áp dụng cho mọi test script; thiếu N2 bây giờ fail rõ BLOCKED, không xanh giả. contracts:check/mock thực sự chạy và fail ERR_MODULE_NOT_FOUND; ownership thực sự chạy và fail bootstrap như thiết kế.

## Blocker và quyết định

Ranh giới bắt buộc: chưa có tag baseline-v1 được nhóm tích hợp trên main; dừng tại N1 Mốc 0. Thiếu N2 ports/gateway/contract mock/test scripts; thiếu username CODEOWNERS và bootstrap ownership review; DomainPort/factory/MessageProjection cần N2 review. Chi tiết IR-01…IR-12 trong INTEGRATION_REQUESTS.

Chọn Fastify + SQL tường minh, Node24/TS strict, scrypt Node crypto, jose JWT, JSON Schema nguồn sinh artifacts. Checksum chuẩn hóa CRLF/LF để đa nền tảng. D_0004 calls được dựng schema/stub baseline, chưa bật lifecycle. Không physical delete conversation, không Message CALL/unread mới. Contract còn thiếu reset delivery, signaling heartbeat reporting và chữ ký DomainPort được ghi yêu cầu review, không tự thay hành vi v1.

Ban đầu Docker daemon tắt/psql không có PATH; đã khởi động Docker Desktop và dùng PostgreSQL container riêng nên không còn BLOCKED PostgreSQL. Dùng local exclude cho node_modules/dist/env/TURN config, không sửa .gitignore của N4. Env/secret random chỉ ở local file không stage.

## Tự kiểm tra và bàn giao

Theo TEST_GUIDE để chạy DB/migrate/test/server; theo API_GUIDE xem response thật và contract fixture. N2 xem factories/ports/Tx trước, Android xem OpenAPI/fixture và phân biệt stub. Nhóm review PR từ akhoa, tích hợp các baseline, tạo tag bởi nhóm rồi mới tiếp tục Mốc 1. N1 không tạo tag, không merge/push main.

## Git

Đã chia commit: `2b75cb8` foundation/stubs, `ec59c58` contract/schema/fixture, `95723e1` migration/runner/seed, `b42d65a` tests/CI/infrastructure. Tài liệu bàn giao được commit riêng sau đó. Đã kiểm tra staged diff/check, đường dẫn ownership theo phạm vi người dùng và secret local; không có file input/env/node_modules/dist/Android trong index. Kiểm tra ownership chính thức bằng rules base vẫn BLOCKED như trên; kiểm tra phạm vi local không thay thế quy trình review này.

Trạng thái trước commit docs: đã fetch/merge origin/main (Already up to date), chưa có baseline-v1, đang chuẩn bị `git push -u origin akhoa`. Không push main/force/reset/rebase; kết quả push và remote SHA bổ sung sau khi thực hiện.

## File inventory

75 new files; no pre-existing tracked source files modified. Input documents and local secrets/artifacts excluded.

| File | Purpose |
|---|---|
| `.github/CODEOWNERS` | CI/ownership review configuration |
| `.github/workflows/server.yml` | CI/ownership review configuration |
| `.ownership.yml` | CI/ownership review configuration |
| `contracts/common/schema.json` | Machine-readable v1 schema/OpenAPI/fixture or reproducible generator |
| `contracts/domain/generate.mjs` | Machine-readable v1 schema/OpenAPI/fixture or reproducible generator |
| `contracts/domain/openapi.json` | Machine-readable v1 schema/OpenAPI/fixture or reproducible generator |
| `contracts/domain/routes.json` | Machine-readable v1 schema/OpenAPI/fixture or reproducible generator |
| `contracts/domain/schema.json` | Machine-readable v1 schema/OpenAPI/fixture or reproducible generator |
| `contracts/fixtures/domain/errors.json` | Machine-readable v1 schema/OpenAPI/fixture or reproducible generator |
| `contracts/fixtures/domain/http.json` | Machine-readable v1 schema/OpenAPI/fixture or reproducible generator |
| `contracts/fixtures/domain/scenarios.json` | Machine-readable v1 schema/OpenAPI/fixture or reproducible generator |
| `docs/n1/API_GUIDE.md` | Vietnamese handoff guide/report |
| `docs/n1/ARCHITECTURE.md` | Vietnamese handoff guide/report |
| `docs/n1/DATABASE.md` | Vietnamese handoff guide/report |
| `docs/n1/IMPLEMENTATION_PLAN.md` | Vietnamese handoff guide/report |
| `docs/n1/IMPLEMENTATION_REPORT.md` | Vietnamese handoff guide/report |
| `docs/n1/INTEGRATION_GUIDE.md` | Vietnamese handoff guide/report |
| `docs/n1/INTEGRATION_REQUESTS.md` | Vietnamese handoff guide/report |
| `docs/n1/README.md` | Vietnamese handoff guide/report |
| `docs/n1/TEST_GUIDE.md` | Vietnamese handoff guide/report |
| `infra/compose.yml` | Isolated local PostgreSQL/server or TURN template |
| `infra/n1.env.example` | Isolated local PostgreSQL/server or TURN template |
| `infra/postgres/init.sql` | Isolated local PostgreSQL/server or TURN template |
| `infra/turn/README.md` | Isolated local PostgreSQL/server or TURN template |
| `infra/turn/compose.yml` | Isolated local PostgreSQL/server or TURN template |
| `infra/turn/turnserver.conf.example` | Isolated local PostgreSQL/server or TURN template |
| `scripts/db/demo.ts` | Migration, seed or base ownership tooling |
| `scripts/db/migrate.ts` | Migration, seed or base ownership tooling |
| `scripts/db/ownership.ts` | Migration, seed or base ownership tooling |
| `scripts/db/package.json` | Migration, seed or base ownership tooling |
| `scripts/db/seed.ts` | Migration, seed or base ownership tooling |
| `server/Dockerfile` | Pinned server build/dependencies/container |
| `server/migrations/domain/D_0001_identity/migration.json` | Domain baseline SQL/dependency metadata |
| `server/migrations/domain/D_0001_identity/up.sql` | Domain baseline SQL/dependency metadata |
| `server/migrations/domain/D_0002_conversations/migration.json` | Domain baseline SQL/dependency metadata |
| `server/migrations/domain/D_0002_conversations/up.sql` | Domain baseline SQL/dependency metadata |
| `server/migrations/domain/D_0003_social_polls/migration.json` | Domain baseline SQL/dependency metadata |
| `server/migrations/domain/D_0003_social_polls/up.sql` | Domain baseline SQL/dependency metadata |
| `server/migrations/domain/D_0004_calls/migration.json` | Domain baseline SQL/dependency metadata |
| `server/migrations/domain/D_0004_calls/up.sql` | Domain baseline SQL/dependency metadata |
| `server/package-lock.json` | Pinned server build/dependencies/container |
| `server/package.json` | Pinned server build/dependencies/container |
| `server/src/bootstrap/app.ts` | Server composition/startup and N2 factory seam |
| `server/src/bootstrap/factories.ts` | Server composition/startup and N2 factory seam |
| `server/src/bootstrap/main.ts` | Server composition/startup and N2 factory seam |
| `server/src/domain/access/repository.ts` | Actual domain access policy and parameterized SQL |
| `server/src/domain/access/service.ts` | Actual domain access policy and parameterized SQL |
| `server/src/domain/calls/index.ts` | Disabled module factory, route manifest loader and explicit baseline stub |
| `server/src/domain/conversations/index.ts` | Disabled module factory, route manifest loader and explicit baseline stub |
| `server/src/domain/groups/index.ts` | Disabled module factory, route manifest loader and explicit baseline stub |
| `server/src/domain/identity/index.ts` | Disabled module factory, route manifest loader and explicit baseline stub |
| `server/src/domain/polls/index.ts` | Disabled module factory, route manifest loader and explicit baseline stub |
| `server/src/domain/social/index.ts` | Disabled module factory, route manifest loader and explicit baseline stub |
| `server/src/domain/specification.ts` | Disabled module factory, route manifest loader and explicit baseline stub |
| `server/src/domain/stub.ts` | Disabled module factory, route manifest loader and explicit baseline stub |
| `server/src/foundation/auth.ts` | Shared server foundation, security, transaction, DTO or port |
| `server/src/foundation/config.ts` | Shared server foundation, security, transaction, DTO or port |
| `server/src/foundation/db.ts` | Shared server foundation, security, transaction, DTO or port |
| `server/src/foundation/dto.ts` | Shared server foundation, security, transaction, DTO or port |
| `server/src/foundation/errors.ts` | Shared server foundation, security, transaction, DTO or port |
| `server/src/foundation/eslint.config.mjs` | Shared server foundation, security, transaction, DTO or port |
| `server/src/foundation/http.ts` | Shared server foundation, security, transaction, DTO or port |
| `server/src/foundation/migrations.ts` | Shared server foundation, security, transaction, DTO or port |
| `server/src/foundation/ports.ts` | Shared server foundation, security, transaction, DTO or port |
| `server/src/foundation/run-tests.ts` | Shared server foundation, security, transaction, DTO or port |
| `server/src/foundation/security.ts` | Shared server foundation, security, transaction, DTO or port |
| `server/tests/domain/contracts.unit.test.ts` | Independent provider/unit/PostgreSQL tests and test adapters |
| `server/tests/domain/database-host.ts` | Independent provider/unit/PostgreSQL tests and test adapters |
| `server/tests/domain/fake-ports.ts` | Independent provider/unit/PostgreSQL tests and test adapters |
| `server/tests/domain/foundation.unit.test.ts` | Independent provider/unit/PostgreSQL tests and test adapters |
| `server/tests/domain/migrations.database.test.ts` | Independent provider/unit/PostgreSQL tests and test adapters |
| `server/tests/domain/ports.unit.test.ts` | Independent provider/unit/PostgreSQL tests and test adapters |
| `server/tests/domain/postgres.integration.test.ts` | Independent provider/unit/PostgreSQL tests and test adapters |
| `server/tests/domain/test-host.ts` | Independent provider/unit/PostgreSQL tests and test adapters |
| `server/tsconfig.json` | Pinned server build/dependencies/container |
