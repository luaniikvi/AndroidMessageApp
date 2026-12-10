# Báo cáo triển khai thực tế — N1 Mốc 0

## Phương án B — checkpoint Mốc 1, 08/12/2026

Người dùng đã cho phép phát triển Mốc 1–4 độc lập, thay điều kiện dừng chờ baseline trong lịch sử Mốc 0 bên dưới. Đã đọc lại đầy đủ ba input, chín tài liệu N1, source/schema/generator/fixture/migration/test/CI; kiểm chứng Mốc 0 bằng npm ci/lint/typecheck/build/56 test và PostgreSQL integration/migrations PASS. Git branch akhoa, chỉ input untracked, origin/main merge Already up to date.

M1: identity đã có 10 handler thật (register/login/refresh/logout/reset request/confirm/me/profile/password/privacy), SQL/session hash/scrypt/JWT, refresh rotate Tx, revoke DB và event sau commit, delivery DI. Conversations có 4 handler thật, unique DIRECT, hidden/preferences, ChatSummaryPort và snapshot danh sách mã hóa actor/query/TTL. Profile/search/activity sẽ nối trong module social ở commit kế tiếp. D_0005_pagination bổ sung domain.list_snapshots; D_0001–4 giữ nguyên.

Kiểm thử PostgreSQL provider M1 PASS: đăng ký/login, trùng email, password không trim, refresh đồng thời chỉ một thành công, profile/privacy/attachment deny, DIRECT đồng thời 201+200 cùng ID, preferences/hidden/open lại, password revoke phiên khác, reset qua fake delivery không trả token HTTP, one-use và logout. PostgreSQL foundation test vẫn PASS. Đây là FAKE PORT TEST PASS với PostgreSQL thật, chưa phải tích hợp N2/email thật. Chưa bật calls, module khác tiếp tục ở M2/M4. Script kiểm tra scope/secret cục bộ không thay CI ownership từ base.

## Phương án B — checkpoint Mốc 2

M1 `7ba6ba5` đã push origin/akhoa. Thêm social repository/service/handlers: user search/public/activity, friend request send/list/action, friends/delete, blocks/list/put/delete. Thêm groups repository/service/handlers: idempotent create, metadata/avatar port, members/add/remove/role/owner/leave. Thêm polls repository/service/handlers: create/GET/vote/change/close, MessageCommands chung Tx, rollback nếu adapter lỗi. Không sửa D_0001–4 hoặc bảng messaging. Block giữ friendship/pending và nhóm theo contract, chặn tương tác riêng qua policy.

PostgreSQL provider M2 PASS 26 successful operations; kiểm tra schema response thật, role outsider/self-escalation, owner transfer, membership revoke, idempotency conflict, vote/đổi/đóng, fake message failure rollback poll/events, cursor sai actor/query. Tổng integration 3 scenario PASS; lint/typecheck PASS. N2 thật vẫn BLOCKED; group/poll events chỉ xác minh fake delivery sau commit. Calls xử lý block/session termination sẽ nối ở M4, chưa tuyên bố pass phần đó.

## Phương án B — checkpoint Mốc 3

Thêm security.integration.test.ts: request friendship/accept đồng thời, group/poll retry đồng thời, vote một người/close race, owner transfer race vẫn một OWNER, cursor expiry/actor/query, SQL injection string không thành SQL, privacy FRIENDS, reset expired, avatar ownership, missing summary rollback DIRECT, block giữ READ/từ chối SEND, solo leave archive, integrated host thiếu N2 trả503. Các kiểm tra chạy PostgreSQL thật và fake ports, không đọc/ghi messaging. Thêm upgrade từ D_0001–4 đã push: seed user/membership thật, nâng D_0005, bảo toàn password hash/member. Không sửa migration cũ. N1 global advisory write gate giữ consistency; N2 phải gọi AccessPort(tx) lấy shared gate, cần review thông lượng/thứ tự lock trước tích hợp thật.

## Phương án B — checkpoint Mốc 4

M2 a933530 và M3 48fbb80 đã push akhoa. Calls đã thay đủ9 handler bằng repository/service/policy/signaling/ICE thật; create busy lock2user cùng Tx, retry trước busy, accept session đầu thắng, connected hai bên, terminal end/version, timeout45s/30s và signaling>30s, startup worker sweep. Block và identity revoke/reset/password/logout gọi finish trong cùng Tx. Call history chỉ hai participant, canControl theo session. D_0006_call_signaling lưu negotiation IDs/hash dedup/rate metadata tạm, xóa khi end, không payload SDP/ICE/media. IR-09 thêm signalingActivity.heartbeat nội bộ optional trong factory, giữ nguyên CallSignalingPort; N2 chưa review/tích hợp heartbeat thật.

Test calls.unit và calls.integration/call-races.integration PASS: cả9 provider API validate response thật, fake clock timeout, reverse-create/accept/end races, worker revoke tồn đọng, signal peer/session/role/schema/UTF8 size/idempotency/stale/rate, credential HMAC/expiry, block/logout kết thúc và gỡ locks. Tổng6 PostgreSQL integration scenarios và3 migration scenarios PASS. ICE issuance kiểm tra lại trong Tx để tránh block/end giữa hai lần đọc. Conversation/poll GET cũng giữ shared gate khi projection để revoke không xen giữa. Stub chung và unavailable stub helper bị loại bỏ; không còn handler nghiệp vụ503 cố định.503 còn cho dependency thật chưa cấu hình. Chưa kiểm thử relay/FCM/email/WebRTC/TURN Internet hoặc Android.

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

Đã fetch/merge origin/main trước push (Already up to date), chưa có baseline-v1. `git push -u origin akhoa` thành công: remote từ 6e34d01 lên `3f9ca10379da8a89672c76bf5bdc510dc4f24083` (commit docs thứ năm). `git ls-remote --heads origin akhoa` khớp tuyệt đối `git rev-parse HEAD` tại thời điểm kiểm tra; tracking origin/akhoa đã thiết lập. Không push main/force/reset/rebase. Commit cập nhật xác nhận bàn giao này được push tiếp trên cùng akhoa; SHA hiện tại xem `git log -1`/`git ls-remote`.

Working tree sau đợt push đầu chỉ còn `docs/n1/input/` untracked (ba file đã đọc), không có thay đổi tracked chưa commit. Server Docker N1 đã chạy ở 127.0.0.1:3101; DB riêng 54311 còn giữ dữ liệu demo. Không có baseline chung/PR merge/tag tự tạo. Nhiệm vụ tiếp theo của nhóm: review IR-01…IR-12 và baseline PR, cung cấp N2/Android, rồi xác nhận baseline-v1 để N1 tiếp tục Mốc 1.

Đợt cập nhật báo cáo `361f94a` đã push thành công. Rà soát cuối bổ sung policy: activityVisible=false luôn trả policy không cho xem, kể cả actor tự gọi profile của mình, đúng quy tắc UNKNOWN v1. Đã thêm assertion PostgreSQL và chạy lại lint/typecheck/integration PASS; sửa cùng test/báo cáo được commit riêng trên akhoa.

## Danh mục file tạo mới

75 file tạo mới; không sửa source đã được theo dõi trước đó. Loại trừ tài liệu đầu vào, secret và build output cục bộ.

| File | Mục đích |
|---|---|
| `.github/CODEOWNERS` | Cấu hình CI/ownership cần review |
| `.github/workflows/server.yml` | Cấu hình CI/ownership cần review |
| `.ownership.yml` | Cấu hình CI/ownership cần review |
| `contracts/common/schema.json` | Schema/OpenAPI/fixture v1 hoặc nguồn sinh artifacts |
| `contracts/domain/generate.mjs` | Schema/OpenAPI/fixture v1 hoặc nguồn sinh artifacts |
| `contracts/domain/openapi.json` | Schema/OpenAPI/fixture v1 hoặc nguồn sinh artifacts |
| `contracts/domain/routes.json` | Schema/OpenAPI/fixture v1 hoặc nguồn sinh artifacts |
| `contracts/domain/schema.json` | Schema/OpenAPI/fixture v1 hoặc nguồn sinh artifacts |
| `contracts/fixtures/domain/errors.json` | Schema/OpenAPI/fixture v1 hoặc nguồn sinh artifacts |
| `contracts/fixtures/domain/http.json` | Schema/OpenAPI/fixture v1 hoặc nguồn sinh artifacts |
| `contracts/fixtures/domain/scenarios.json` | Schema/OpenAPI/fixture v1 hoặc nguồn sinh artifacts |
| `docs/n1/API_GUIDE.md` | Tài liệu hướng dẫn và báo cáo bàn giao tiếng Việt |
| `docs/n1/ARCHITECTURE.md` | Tài liệu hướng dẫn và báo cáo bàn giao tiếng Việt |
| `docs/n1/DATABASE.md` | Tài liệu hướng dẫn và báo cáo bàn giao tiếng Việt |
| `docs/n1/IMPLEMENTATION_PLAN.md` | Tài liệu hướng dẫn và báo cáo bàn giao tiếng Việt |
| `docs/n1/IMPLEMENTATION_REPORT.md` | Tài liệu hướng dẫn và báo cáo bàn giao tiếng Việt |
| `docs/n1/INTEGRATION_GUIDE.md` | Tài liệu hướng dẫn và báo cáo bàn giao tiếng Việt |
| `docs/n1/INTEGRATION_REQUESTS.md` | Tài liệu hướng dẫn và báo cáo bàn giao tiếng Việt |
| `docs/n1/README.md` | Tài liệu hướng dẫn và báo cáo bàn giao tiếng Việt |
| `docs/n1/TEST_GUIDE.md` | Tài liệu hướng dẫn và báo cáo bàn giao tiếng Việt |
| `infra/compose.yml` | PostgreSQL/server local riêng hoặc cấu hình mẫu TURN |
| `infra/n1.env.example` | PostgreSQL/server local riêng hoặc cấu hình mẫu TURN |
| `infra/postgres/init.sql` | PostgreSQL/server local riêng hoặc cấu hình mẫu TURN |
| `infra/turn/README.md` | PostgreSQL/server local riêng hoặc cấu hình mẫu TURN |
| `infra/turn/compose.yml` | PostgreSQL/server local riêng hoặc cấu hình mẫu TURN |
| `infra/turn/turnserver.conf.example` | PostgreSQL/server local riêng hoặc cấu hình mẫu TURN |
| `scripts/db/demo.ts` | Công cụ migration, seed hoặc ownership theo base |
| `scripts/db/migrate.ts` | Công cụ migration, seed hoặc ownership theo base |
| `scripts/db/ownership.ts` | Công cụ migration, seed hoặc ownership theo base |
| `scripts/db/package.json` | Công cụ migration, seed hoặc ownership theo base |
| `scripts/db/seed.ts` | Công cụ migration, seed hoặc ownership theo base |
| `server/Dockerfile` | Build/dependency/container server có phiên bản cố định |
| `server/migrations/domain/D_0001_identity/migration.json` | SQL nền domain và metadata dependency |
| `server/migrations/domain/D_0001_identity/up.sql` | SQL nền domain và metadata dependency |
| `server/migrations/domain/D_0002_conversations/migration.json` | SQL nền domain và metadata dependency |
| `server/migrations/domain/D_0002_conversations/up.sql` | SQL nền domain và metadata dependency |
| `server/migrations/domain/D_0003_social_polls/migration.json` | SQL nền domain và metadata dependency |
| `server/migrations/domain/D_0003_social_polls/up.sql` | SQL nền domain và metadata dependency |
| `server/migrations/domain/D_0004_calls/migration.json` | SQL nền domain và metadata dependency |
| `server/migrations/domain/D_0004_calls/up.sql` | SQL nền domain và metadata dependency |
| `server/package-lock.json` | Build/dependency/container server có phiên bản cố định |
| `server/package.json` | Build/dependency/container server có phiên bản cố định |
| `server/src/bootstrap/app.ts` | Ghép và khởi động server, điểm ghép factory N2 |
| `server/src/bootstrap/factories.ts` | Ghép và khởi động server, điểm ghép factory N2 |
| `server/src/bootstrap/main.ts` | Ghép và khởi động server, điểm ghép factory N2 |
| `server/src/domain/access/repository.ts` | Policy truy cập domain thật và SQL có tham số |
| `server/src/domain/access/service.ts` | Policy truy cập domain thật và SQL có tham số |
| `server/src/domain/calls/index.ts` | Factory module chưa bật, đọc manifest route hoặc stub rõ ràng |
| `server/src/domain/conversations/index.ts` | Factory module chưa bật, đọc manifest route hoặc stub rõ ràng |
| `server/src/domain/groups/index.ts` | Factory module chưa bật, đọc manifest route hoặc stub rõ ràng |
| `server/src/domain/identity/index.ts` | Factory module chưa bật, đọc manifest route hoặc stub rõ ràng |
| `server/src/domain/polls/index.ts` | Factory module chưa bật, đọc manifest route hoặc stub rõ ràng |
| `server/src/domain/social/index.ts` | Factory module chưa bật, đọc manifest route hoặc stub rõ ràng |
| `server/src/domain/specification.ts` | Factory module chưa bật, đọc manifest route hoặc stub rõ ràng |
| `server/src/domain/stub.ts` | Factory module chưa bật, đọc manifest route hoặc stub rõ ràng |
| `server/src/foundation/auth.ts` | Foundation chung: bảo mật, transaction, DTO hoặc port |
| `server/src/foundation/config.ts` | Foundation chung: bảo mật, transaction, DTO hoặc port |
| `server/src/foundation/db.ts` | Foundation chung: bảo mật, transaction, DTO hoặc port |
| `server/src/foundation/dto.ts` | Foundation chung: bảo mật, transaction, DTO hoặc port |
| `server/src/foundation/errors.ts` | Foundation chung: bảo mật, transaction, DTO hoặc port |
| `server/src/foundation/eslint.config.mjs` | Foundation chung: bảo mật, transaction, DTO hoặc port |
| `server/src/foundation/http.ts` | Foundation chung: bảo mật, transaction, DTO hoặc port |
| `server/src/foundation/migrations.ts` | Foundation chung: bảo mật, transaction, DTO hoặc port |
| `server/src/foundation/ports.ts` | Foundation chung: bảo mật, transaction, DTO hoặc port |
| `server/src/foundation/run-tests.ts` | Foundation chung: bảo mật, transaction, DTO hoặc port |
| `server/src/foundation/security.ts` | Foundation chung: bảo mật, transaction, DTO hoặc port |
| `server/tests/domain/contracts.unit.test.ts` | Kiểm thử provider/unit/PostgreSQL độc lập và adapter test |
| `server/tests/domain/database-host.ts` | Kiểm thử provider/unit/PostgreSQL độc lập và adapter test |
| `server/tests/domain/fake-ports.ts` | Kiểm thử provider/unit/PostgreSQL độc lập và adapter test |
| `server/tests/domain/foundation.unit.test.ts` | Kiểm thử provider/unit/PostgreSQL độc lập và adapter test |
| `server/tests/domain/migrations.database.test.ts` | Kiểm thử provider/unit/PostgreSQL độc lập và adapter test |
| `server/tests/domain/ports.unit.test.ts` | Kiểm thử provider/unit/PostgreSQL độc lập và adapter test |
| `server/tests/domain/postgres.integration.test.ts` | Kiểm thử provider/unit/PostgreSQL độc lập và adapter test |
| `server/tests/domain/test-host.ts` | Kiểm thử provider/unit/PostgreSQL độc lập và adapter test |
| `server/tsconfig.json` | Build/dependency/container server có phiên bản cố định |

## Ma trận 46 API — phương án B

Tất cả handler IMPLEMENTED; không còn stub N1. Database integration/provider kiểm success thật46/46 qua HTTP với PostgreSQL. UNIT TEST PASS ở cộtunit là schema/auth/validation chung; services.unit.test.ts kiểm guard của identity/social/conversations/groups/polls, thêm unit riêng foundation/cursor/calls. Không tuyên bố mọi nhánh SQL service đều có isolated unit test; các scenario integration kiểm nghiệp vụ/authorization/concurrency trên PostgreSQL, fakeN2 có fail/deny/rollback. REAL INTEGRATION PASS với N2/email/gateway/media **chưa có**.

| Method/endpoint | Module/file | Dependency | Implementation | Unit | DB/provider | Fake ports | Tích hợp N2 thật / giới hạn |
|---|---|---|---|---|---|---|---|
| POST `/api/v1/auth/register` | identity/index.ts → service.ts → repository.ts | Không trực tiếp (UserPublic qua AccessPort N1) | IMPLEMENTED | UNIT TEST PASS (schema/auth chung) | DATABASE INTEGRATION PASS | FAKE PORT TEST PASS | BLOCKED; xem IR03/04/06/08/09/10/11 |
| POST `/api/v1/auth/login` | identity/index.ts → service.ts → repository.ts | Không trực tiếp (UserPublic qua AccessPort N1) | IMPLEMENTED | UNIT TEST PASS (schema/auth chung) | DATABASE INTEGRATION PASS | FAKE PORT TEST PASS | BLOCKED; xem IR03/04/06/08/09/10/11 |
| POST `/api/v1/auth/refresh` | identity/index.ts → service.ts → repository.ts | Không trực tiếp (UserPublic qua AccessPort N1) | IMPLEMENTED | UNIT TEST PASS (schema/auth chung) | DATABASE INTEGRATION PASS | FAKE PORT TEST PASS | BLOCKED; xem IR03/04/06/08/09/10/11 |
| POST `/api/v1/auth/logout` | identity/index.ts → service.ts → repository.ts | EventPublisher khi revoke | IMPLEMENTED | UNIT TEST PASS (schema/auth chung) | DATABASE INTEGRATION PASS | FAKE PORT TEST PASS | BLOCKED; xem IR03/04/06/08/09/10/11 |
| POST `/api/v1/auth/password-reset/request` | identity/index.ts → service.ts → repository.ts | ResetDelivery | IMPLEMENTED | UNIT TEST PASS (schema/auth chung) | DATABASE INTEGRATION PASS | FAKE PORT TEST PASS | BLOCKED; xem IR03/04/06/08/09/10/11 |
| POST `/api/v1/auth/password-reset/confirm` | identity/index.ts → service.ts → repository.ts | EventPublisher khi revoke | IMPLEMENTED | UNIT TEST PASS (schema/auth chung) | DATABASE INTEGRATION PASS | FAKE PORT TEST PASS | BLOCKED; xem IR03/04/06/08/09/10/11 |
| GET `/api/v1/me` | identity/index.ts → service.ts → repository.ts | Không trực tiếp (UserPublic qua AccessPort N1) | IMPLEMENTED | UNIT TEST PASS (schema/auth chung) | DATABASE INTEGRATION PASS | FAKE PORT TEST PASS | BLOCKED; xem IR03/04/06/08/09/10/11 |
| PATCH `/api/v1/me` | identity/index.ts → service.ts → repository.ts | AttachmentPort nếu gán ảnh | IMPLEMENTED | UNIT TEST PASS (schema/auth chung) | DATABASE INTEGRATION PASS | FAKE PORT TEST PASS | BLOCKED; xem IR03/04/06/08/09/10/11 |
| PUT `/api/v1/me/password` | identity/index.ts → service.ts → repository.ts | EventPublisher khi revoke | IMPLEMENTED | UNIT TEST PASS (schema/auth chung) | DATABASE INTEGRATION PASS | FAKE PORT TEST PASS | BLOCKED; xem IR03/04/06/08/09/10/11 |
| PATCH `/api/v1/me/privacy` | identity/index.ts → service.ts → repository.ts | Không trực tiếp (UserPublic qua AccessPort N1) | IMPLEMENTED | UNIT TEST PASS (schema/auth chung) | DATABASE INTEGRATION PASS | FAKE PORT TEST PASS | BLOCKED; xem IR03/04/06/08/09/10/11 |
| GET `/api/v1/users` | social/index.ts → service.ts → repository.ts | Không trực tiếp (UserPublic qua AccessPort N1) | IMPLEMENTED | UNIT TEST PASS (schema/auth chung) | DATABASE INTEGRATION PASS | FAKE PORT TEST PASS | BLOCKED; xem IR03/04/06/08/09/10/11 |
| GET `/api/v1/users/{userId}` | social/index.ts → service.ts → repository.ts | Không trực tiếp (UserPublic qua AccessPort N1) | IMPLEMENTED | UNIT TEST PASS (schema/auth chung) | DATABASE INTEGRATION PASS | FAKE PORT TEST PASS | BLOCKED; xem IR03/04/06/08/09/10/11 |
| GET `/api/v1/users/{userId}/activity` | social/index.ts → service.ts → repository.ts | PresencePort (khi policy cho phép) | IMPLEMENTED | UNIT TEST PASS (schema/auth chung) | DATABASE INTEGRATION PASS | FAKE PORT TEST PASS | BLOCKED; xem IR03/04/06/08/09/10/11 |
| POST `/api/v1/friend-requests` | social/index.ts → service.ts → repository.ts | Không trực tiếp (UserPublic qua AccessPort N1) | IMPLEMENTED | UNIT TEST PASS (schema/auth chung) | DATABASE INTEGRATION PASS | FAKE PORT TEST PASS | BLOCKED; xem IR03/04/06/08/09/10/11 |
| GET `/api/v1/friend-requests` | social/index.ts → service.ts → repository.ts | Không trực tiếp (UserPublic qua AccessPort N1) | IMPLEMENTED | UNIT TEST PASS (schema/auth chung) | DATABASE INTEGRATION PASS | FAKE PORT TEST PASS | BLOCKED; xem IR03/04/06/08/09/10/11 |
| PUT `/api/v1/friend-requests/{id}` | social/index.ts → service.ts → repository.ts | Không trực tiếp (UserPublic qua AccessPort N1) | IMPLEMENTED | UNIT TEST PASS (schema/auth chung) | DATABASE INTEGRATION PASS | FAKE PORT TEST PASS | BLOCKED; xem IR03/04/06/08/09/10/11 |
| GET `/api/v1/friends` | social/index.ts → service.ts → repository.ts | Không trực tiếp (UserPublic qua AccessPort N1) | IMPLEMENTED | UNIT TEST PASS (schema/auth chung) | DATABASE INTEGRATION PASS | FAKE PORT TEST PASS | BLOCKED; xem IR03/04/06/08/09/10/11 |
| DELETE `/api/v1/friends/{userId}` | social/index.ts → service.ts → repository.ts | Không trực tiếp (UserPublic qua AccessPort N1) | IMPLEMENTED | UNIT TEST PASS (schema/auth chung) | DATABASE INTEGRATION PASS | FAKE PORT TEST PASS | BLOCKED; xem IR03/04/06/08/09/10/11 |
| GET `/api/v1/blocks` | social/index.ts → service.ts → repository.ts | Không trực tiếp (UserPublic qua AccessPort N1) | IMPLEMENTED | UNIT TEST PASS (schema/auth chung) | DATABASE INTEGRATION PASS | FAKE PORT TEST PASS | BLOCKED; xem IR03/04/06/08/09/10/11 |
| PUT `/api/v1/blocks/{userId}` | social/index.ts → service.ts → repository.ts | Không trực tiếp (UserPublic qua AccessPort N1) | IMPLEMENTED | UNIT TEST PASS (schema/auth chung) | DATABASE INTEGRATION PASS | FAKE PORT TEST PASS | BLOCKED; xem IR03/04/06/08/09/10/11 |
| DELETE `/api/v1/blocks/{userId}` | social/index.ts → service.ts → repository.ts | Không trực tiếp (UserPublic qua AccessPort N1) | IMPLEMENTED | UNIT TEST PASS (schema/auth chung) | DATABASE INTEGRATION PASS | FAKE PORT TEST PASS | BLOCKED; xem IR03/04/06/08/09/10/11 |
| POST `/api/v1/conversations/direct` | conversations/index.ts → service.ts → repository.ts | ChatSummaryPort/EventPublisher | IMPLEMENTED | UNIT TEST PASS (schema/auth chung) | DATABASE INTEGRATION PASS | FAKE PORT TEST PASS | BLOCKED; xem IR03/04/06/08/09/10/11 |
| GET `/api/v1/conversations` | conversations/index.ts → service.ts → repository.ts | ChatSummaryPort/EventPublisher | IMPLEMENTED | UNIT TEST PASS (schema/auth chung) | DATABASE INTEGRATION PASS | FAKE PORT TEST PASS | BLOCKED; xem IR03/04/06/08/09/10/11 |
| GET `/api/v1/conversations/{id}` | conversations/index.ts → service.ts → repository.ts | ChatSummaryPort/EventPublisher | IMPLEMENTED | UNIT TEST PASS (schema/auth chung) | DATABASE INTEGRATION PASS | FAKE PORT TEST PASS | BLOCKED; xem IR03/04/06/08/09/10/11 |
| PATCH `/api/v1/conversations/{id}/preferences` | conversations/index.ts → service.ts → repository.ts | ChatSummaryPort/EventPublisher | IMPLEMENTED | UNIT TEST PASS (schema/auth chung) | DATABASE INTEGRATION PASS | FAKE PORT TEST PASS | BLOCKED; xem IR03/04/06/08/09/10/11 |
| POST `/api/v1/groups` | groups/index.ts → service.ts → repository.ts | ChatSummaryPort/AttachmentPort/EventPublisher | IMPLEMENTED | UNIT TEST PASS (schema/auth chung) | DATABASE INTEGRATION PASS | FAKE PORT TEST PASS | BLOCKED; xem IR03/04/06/08/09/10/11 |
| PATCH `/api/v1/groups/{id}` | groups/index.ts → service.ts → repository.ts | ChatSummaryPort/AttachmentPort/EventPublisher | IMPLEMENTED | UNIT TEST PASS (schema/auth chung) | DATABASE INTEGRATION PASS | FAKE PORT TEST PASS | BLOCKED; xem IR03/04/06/08/09/10/11 |
| GET `/api/v1/groups/{id}/members` | groups/index.ts → service.ts → repository.ts | ChatSummaryPort/AttachmentPort/EventPublisher | IMPLEMENTED | UNIT TEST PASS (schema/auth chung) | DATABASE INTEGRATION PASS | FAKE PORT TEST PASS | BLOCKED; xem IR03/04/06/08/09/10/11 |
| POST `/api/v1/groups/{id}/members` | groups/index.ts → service.ts → repository.ts | ChatSummaryPort/AttachmentPort/EventPublisher | IMPLEMENTED | UNIT TEST PASS (schema/auth chung) | DATABASE INTEGRATION PASS | FAKE PORT TEST PASS | BLOCKED; xem IR03/04/06/08/09/10/11 |
| PATCH `/api/v1/groups/{id}/members/{userId}` | groups/index.ts → service.ts → repository.ts | ChatSummaryPort/AttachmentPort/EventPublisher | IMPLEMENTED | UNIT TEST PASS (schema/auth chung) | DATABASE INTEGRATION PASS | FAKE PORT TEST PASS | BLOCKED; xem IR03/04/06/08/09/10/11 |
| DELETE `/api/v1/groups/{id}/members/{userId}` | groups/index.ts → service.ts → repository.ts | ChatSummaryPort/AttachmentPort/EventPublisher | IMPLEMENTED | UNIT TEST PASS (schema/auth chung) | DATABASE INTEGRATION PASS | FAKE PORT TEST PASS | BLOCKED; xem IR03/04/06/08/09/10/11 |
| PUT `/api/v1/groups/{id}/owner` | groups/index.ts → service.ts → repository.ts | ChatSummaryPort/AttachmentPort/EventPublisher | IMPLEMENTED | UNIT TEST PASS (schema/auth chung) | DATABASE INTEGRATION PASS | FAKE PORT TEST PASS | BLOCKED; xem IR03/04/06/08/09/10/11 |
| POST `/api/v1/groups/{id}/leave` | groups/index.ts → service.ts → repository.ts | ChatSummaryPort/AttachmentPort/EventPublisher | IMPLEMENTED | UNIT TEST PASS (schema/auth chung) | DATABASE INTEGRATION PASS | FAKE PORT TEST PASS | BLOCKED; xem IR03/04/06/08/09/10/11 |
| POST `/api/v1/conversations/{id}/polls` | polls/index.ts → service.ts → repository.ts | MessageCommands/EventPublisher | IMPLEMENTED | UNIT TEST PASS (schema/auth chung) | DATABASE INTEGRATION PASS | FAKE PORT TEST PASS | BLOCKED; xem IR03/04/06/08/09/10/11 |
| GET `/api/v1/polls/{pollId}` | polls/index.ts → service.ts → repository.ts | MessageCommands/EventPublisher | IMPLEMENTED | UNIT TEST PASS (schema/auth chung) | DATABASE INTEGRATION PASS | FAKE PORT TEST PASS | BLOCKED; xem IR03/04/06/08/09/10/11 |
| PUT `/api/v1/polls/{pollId}/vote` | polls/index.ts → service.ts → repository.ts | MessageCommands/EventPublisher | IMPLEMENTED | UNIT TEST PASS (schema/auth chung) | DATABASE INTEGRATION PASS | FAKE PORT TEST PASS | BLOCKED; xem IR03/04/06/08/09/10/11 |
| POST `/api/v1/polls/{pollId}/close` | polls/index.ts → service.ts → repository.ts | MessageCommands/EventPublisher | IMPLEMENTED | UNIT TEST PASS (schema/auth chung) | DATABASE INTEGRATION PASS | FAKE PORT TEST PASS | BLOCKED; xem IR03/04/06/08/09/10/11 |
| POST `/api/v1/calls` | calls/index.ts → service.ts → repository.ts | EventPublisher; TURN config; heartbeat N2 | IMPLEMENTED | UNIT TEST PASS (schema/auth chung) | DATABASE INTEGRATION PASS | FAKE PORT TEST PASS | BLOCKED; xem IR03/04/06/08/09/10/11 |
| GET `/api/v1/calls` | calls/index.ts → service.ts → repository.ts | EventPublisher; TURN config; heartbeat N2 | IMPLEMENTED | UNIT TEST PASS (schema/auth chung) | DATABASE INTEGRATION PASS | FAKE PORT TEST PASS | BLOCKED; xem IR03/04/06/08/09/10/11 |
| GET `/api/v1/calls/{callId}` | calls/index.ts → service.ts → repository.ts | EventPublisher; TURN config; heartbeat N2 | IMPLEMENTED | UNIT TEST PASS (schema/auth chung) | DATABASE INTEGRATION PASS | FAKE PORT TEST PASS | BLOCKED; xem IR03/04/06/08/09/10/11 |
| POST `/api/v1/calls/{callId}/accept` | calls/index.ts → service.ts → repository.ts | EventPublisher; TURN config; heartbeat N2 | IMPLEMENTED | UNIT TEST PASS (schema/auth chung) | DATABASE INTEGRATION PASS | FAKE PORT TEST PASS | BLOCKED; xem IR03/04/06/08/09/10/11 |
| POST `/api/v1/calls/{callId}/cancel` | calls/index.ts → service.ts → repository.ts | EventPublisher; TURN config; heartbeat N2 | IMPLEMENTED | UNIT TEST PASS (schema/auth chung) | DATABASE INTEGRATION PASS | FAKE PORT TEST PASS | BLOCKED; xem IR03/04/06/08/09/10/11 |
| POST `/api/v1/calls/{callId}/connected` | calls/index.ts → service.ts → repository.ts | EventPublisher; TURN config; heartbeat N2 | IMPLEMENTED | UNIT TEST PASS (schema/auth chung) | DATABASE INTEGRATION PASS | FAKE PORT TEST PASS | BLOCKED; xem IR03/04/06/08/09/10/11 |
| POST `/api/v1/calls/{callId}/reject` | calls/index.ts → service.ts → repository.ts | EventPublisher; TURN config; heartbeat N2 | IMPLEMENTED | UNIT TEST PASS (schema/auth chung) | DATABASE INTEGRATION PASS | FAKE PORT TEST PASS | BLOCKED; xem IR03/04/06/08/09/10/11 |
| POST `/api/v1/calls/{callId}/end` | calls/index.ts → service.ts → repository.ts | EventPublisher; TURN config; heartbeat N2 | IMPLEMENTED | UNIT TEST PASS (schema/auth chung) | DATABASE INTEGRATION PASS | FAKE PORT TEST PASS | BLOCKED; xem IR03/04/06/08/09/10/11 |
| GET `/api/v1/calls/{callId}/ice-config` | calls/index.ts → service.ts → repository.ts | EventPublisher; TURN config; heartbeat N2 | IMPLEMENTED | UNIT TEST PASS (schema/auth chung) | DATABASE INTEGRATION PASS | FAKE PORT TEST PASS | BLOCKED; xem IR03/04/06/08/09/10/11 |
