# N1 — Server Domain và Foundation

N1 phát triển và bàn giao trên `feat/server-domain`. **46 API thuộc N1** có handler và kiểm tra độc lập với PostgreSQL cùng adapter giả cho dependency N2. Bộ test tích hợp N1+N2 chạy được ở snapshot thử nghiệm. Trạng thái heartbeat trong `contracts/domain/api-status.json` là snapshot lịch sử; gateway runtime hiện có `signalingActivity` heartbeat (xem `server/src/realtime/gateway.mjs`). Hướng dẫn hiện hành: [README gốc](../../README.md), [ARCHITECTURE](../ARCHITECTURE.md). Email/FCM thật, thiết bị Android và TURN Internet vẫn chưa nghiệm thu. Production không fallback sang fake.

## Lộ trình đọc source

1. **Foundation:** `server/src/bootstrap/main.ts`, `app.ts`, `foundation/config.ts`, `http.ts`, `auth.ts`, `security.ts`; config → auth → validate → handler → envelope.
2. **Database:** DATABASE.md; `foundation/db.ts`, `domain-tx.ts`, `migrations.ts`, sáu thư mục `server/migrations/domain/`; D_0001–4 giữ nguyên, D_0005 snapshot, D_0006 signaling metadata.
3. **Authentication:** `domain/identity/index.ts` → `service.ts` → `repository.ts`; đọc `delivery.ts`, refresh/reset/revoke transaction và `identity.integration.test.ts`.
4. **Profile/privacy:** cùng identity service; `domain/access/service.ts`/`repository.ts` che bio/activity, AttachmentPort xác nhận ảnh.
5. **Friends/blocks:** `domain/social/index.ts`, `service.ts`, `repository.ts`; send/accept/reject/cancel, cặp user chuẩn hóa, block không xóa lịch sử hoặc nhóm.
6. **Conversations:** `domain/conversations/`, `foundation/pagination.ts`; unique DIRECT, preferences cá nhân, ChatSummaryPort, cursor snapshot.
7. **Groups:** `domain/groups/`; role/owner/current membership, row lock và revoke room sau commit.
8. **Polls:** `domain/polls/`; vote/version, MessageCommands chung Tx, rollback khi adapter lỗi.
9. **Calls:** `domain/calls/service.ts`, `repository.ts`, `policy.ts`, `signaling.ts`, `ice.ts`; clock/timeouts/session/busy và worker trong main.ts. N1 không có media engine/relay.
10. **Integration N2:** `foundation/ports.ts`, `dto.ts`, `bootstrap/factories.ts`, INTEGRATION_GUIDE.md và INTEGRATION_REQUESTS.md. Đề xuất interface chưa được coi là nhóm đã review.

Mỗi module có index nhận request, service xử lý nghiệp vụ, repository/SQL truy cập schema domain. `domain/module.ts` đăng ký schema/auth và bọc success; không còn stub.ts. Test trong `server/tests/domain/`; runtime-ports.ts chỉ dùng trong test/demo entry rõ ràng. Đường dẫn tính từ root.

Để tự chạy, đọc TEST_GUIDE.md. API_GUIDE.md có đủ46 API và ví dụ, `contracts/domain/postman.json` có collection không chứa credential thật. Checkpoint/commit và ma trận46 API ở IMPLEMENTATION_REPORT.md, bản máy đọc ở `contracts/domain/api-status.json`.
