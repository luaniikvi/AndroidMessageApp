# Kế hoạch triển khai N1

## Phương án B — 08/12/2026

Yêu cầu mới của người dùng thay ranh giới chờ baseline trong phần lịch sử bên dưới. Tiếp tục Mốc 1–4 độc lập trên akhoa, không thay wire contract/ownership, không coi fake N2 là tích hợp thật.

- [ ] M1: thay identity/social profile/conversation handlers; repository SQL, reset delivery DI; snapshot cursor DB D_0005; auth/session/refresh/reset/privacy/provider tests; commit/push.
- [ ] M2: friends/block/group/owner/poll + MessageCommands chung Tx; fake lỗi/rollback/event tests; commit/push.
- [ ] M3: kiểm thử quyền/concurrency/cursor/idempotency, migration upgrade baseline đã push, guard missing ports production; commit/push.
- [ ] M4: calls lifecycle/repository/signaling policy/worker/ICE TURN; fake clock+heartbeat; D_0006 nếu cần, lifecycle/provider tests; commit/push.
- [ ] Tổng rà soát 46 API, báo cáo matrix, Postman/demo có auth, hướng dẫn source tiếng Việt; remote SHA.

Thiết kế nội bộ tách biệt: cursor snapshot lưu ordered ID trong domain, mã hóa gắn actor/query/TTL; N1 write transaction dùng advisory gate chung, thêm row lock user theo ID cho call và conversation cho group. AccessPort(tx) dùng shared gate để N2 không ghi với membership cũ. Đây là đề xuất phối hợp nội bộ chưa được nhóm phê duyệt. ResetDeliveryPort được inject/configure, không đưa reset token vào HTTP response/log.

## Căn cứ và ranh giới

Đã đọc đầy đủ ba file trong `docs/n1/input/` ngày 07/12/2026, bao gồm mục 9 contract và mục 11 phân công về calls. Không chỉnh sửa/stage các file đầu vào. Repo ban đầu chỉ có Android Java/XML, Gradle Kotlin DSL ở root; không di chuyển hoặc sửa Android.

Root đã xác nhận là `C:/Users/SUGARLAP/Desktop/chatApp`, branch `akhoa`, origin `git@github.com:luaniikvi/AndroidMessageApp.git`. HEAD/main ban đầu `6e34d01`; fetch và merge origin/main: already up to date. Chỉ có ba file input untracked. Không có AGENTS.md. Chưa có tag baseline-v1: lượt này chỉ bàn giao Mốc 0 N1, không triển khai nghiệp vụ Mốc 1–4, không tự tạo tag hoặc merge main.

## Checklist Mốc 0

| Trạng thái | Đầu việc / file dự kiến | Dependency | Nghiệm thu |
|---|---|---|---|
| [x] | `server/package*.json`, `tsconfig.json`, `src/bootstrap/` | Node/npm | npm ci, lint, typecheck; server khởi động, health |
| [x] | `src/foundation/config.ts`, `http.ts`, `auth.ts`, `security.ts` | PostgreSQL | config bắt buộc; envelope; validate; session auth thật; rate limit; không log secret |
| [x] | `src/foundation/db.ts`, `migrations.ts`, `scripts/db/` | pg | Tx cùng connection; rollback; afterCommit; checksum, dependency, advisory lock |
| [x] | `server/migrations/domain/D_0001_identity` … `D_0004_calls` | Đồ thị migration v1 | DB rỗng, unique/FK/check; không tạo bảng N2 |
| [x] | `src/foundation/ports.ts`, `dto.ts`, `src/domain/*/index.ts` | N2 review | Fixed exports; AccessPort thật; DomainPort đề xuất; module stub 503 rõ ràng |
| [x] | `contracts/common/`, `contracts/domain/`, `contracts/fixtures/domain/` | N2 schema messaging | OpenAPI/JSON Schema tất cả endpoint N1; request/response/error examples; fixture validation |
| [x] | `server/tests/domain/`, `scripts/db/seed.ts` | DB test độc lập | host độc lập; fake chỉ ở tests; unit, provider stub, DB integration, migration upgrade |
| [~] | `.github/workflows/server.yml`, `.ownership.yml`, `.github/CODEOWNERS` | Nhóm review ownership | rules từ base; thiếu rules bootstrap báo cần review, không tự approve |
| [x] | `server/Dockerfile`, `infra/` | Docker daemon | Compose DB riêng, TURN cấu hình mẫu; không secret thật |
| [x] | `docs/n1/*.md` | Kết quả thực tế | Đường dẫn thật; API chưa bật được ghi rõ; kết quả PASS/BLOCKED/NOT RUN |
| [x] | Commit từng phần, push `akhoa` | SSH origin | Diff ownership/secret, remote SHA trùng local; input không stage |

## Các mốc sau baseline chung (chưa thực hiện)

- [ ] Mốc 1: identity routes/controller/service/repository; account/session, refresh rotation, reset, profile; direct conversation/preferences; provider tests và access concurrency.
- [ ] Mốc 2: social, groups, polls theo module; block/friend transitions, role/owner lock, idempotency; MessageCommands và AttachmentPort thật từ N2; poll + announcement chung Tx.
- [ ] Mốc 3: privacy, revocation, cursor snapshot, concurrency, security, provider/integration/migration upgrade tests đầy đủ.
- [ ] Mốc 4: sau review calls ports/stubs; calls lifecycle 45s/30s/signaling 30s, locks, history, ICE, session ownership; fake lifecycle tests rồi nghiệm thu hai thiết bị/hai mạng/ép TURN với N2/N4.

## Quyết định và điểm cần review

Chọn Fastify + TypeScript strict + node-postgres: routing/JSON Schema có sẵn, repository SQL dễ đọc, Tx tường minh. DomainPort chưa có chữ ký trong tài liệu: đề xuất facade read-only qua AccessPort, ghi trong INTEGRATION_REQUESTS trước khi nhóm chốt. Không thay contract HTTP. DTO Message thuộc N2; domain có bản chiếu wire shape MessageProjection để schema poll độc lập, cần N2 review/chuyển ref sang schema chuẩn tương thích khi có. Không tạo implementation messaging.

Ownership chưa tồn tại trên main: bản đề xuất dùng đúng tên nhánh N1 thực tế `akhoa` theo ủy quyền người dùng; các nhánh còn lại giữ tên trong phân công. CI ownership không tự lấy rules PR làm rules tin cậy khi base chưa có cấu hình; nhóm phải review bootstrap. CODEOWNERS chưa có username N2–N5, ghi yêu cầu nhóm cung cấp thay vì đoán người.

Docker CLI có, daemon chưa chạy; psql không có PATH. Thử môi trường local riêng trước khi báo PostgreSQL BLOCKED. Không drop/reset DB nhóm.

Code và test độc lập Mốc 0 N1 đã bàn giao; port/contract chờ N2 review. Ownership bootstrap, username CODEOWNERS và check N2 vẫn chờ nhóm (IR-01…IR-12). TURN mới là cấu hình mẫu, chưa nghiệm thu media Internet.
