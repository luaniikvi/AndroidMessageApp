# Kiến trúc Mốc 0

Một Node.js/TypeScript strict server, một PostgreSQL, hai schema theo ownership. N1 chỉ tạo `domain`; runner đọc cả domain và messaging. Chọn Fastify vì routing/JSON Schema gọn; node-postgres cho SQL và connection transaction tường minh, dễ trình bày. Không có ORM hoặc microservice. Dependency pin trong package/lockfile, Node 24.17.0; không đụng Gradle Android.

```mermaid
flowchart LR
  H[HTTP Request] --> R[Fastify route]
  R --> A[preValidation: JWT + session DB]
  A --> V[JSON Schema validation]
  V --> S[Domain stub Mốc 0]
  S --> E[503 error envelope]
  N2[N2 messaging qua port] --> P[AccessService]
  P --> Q[AccessRepository]
  Q --> DB[(PostgreSQL domain)]
```

Public auth endpoints bỏ qua yêu cầu access token nhưng vẫn validation/rate limit; Mốc 0 chưa cấp session nên trả 503 khi request hợp lệ. Protected endpoint xác minh JWT HS256 với issuer/audience/expiry và user/session UUID, rồi truy vấn session chưa revoked/chưa hết hạn. Không lấy actor từ body. Test có SessionLookup giả rõ ràng trong test host; server thường dùng `PgSessionLookup` thật.

## Cấu trúc thực tế

| Đường dẫn | Trách nhiệm |
|---|---|
| `server/src/bootstrap/main.ts` | Entrypoint, kiểm tra DB trước listen, shutdown signal |
| `server/src/bootstrap/app.ts` | Composition root, DI, health/ready, rate limit, schema |
| `server/src/bootstrap/factories.ts` | Chữ ký MessagingFactory cho N2; cấu hình module có export createMessagingModule |
| `server/src/foundation/` | Config, JWT/session, scrypt/token hash, errors, HTTP, Tx, runner, DTO/ports |
| `server/src/domain/{identity,social,conversations,groups,polls,calls}/index.ts` | Export factory cố định; mọi module disabled/stub ở Mốc 0 |
| `server/src/domain/stub.ts` | Đăng ký route, auth metadata, schema request; trả 503 |
| `server/src/domain/specification.ts` | Đọc artifacts contract từ `../contracts` khi cwd là server |
| `server/src/domain/access/` | Service policy và repository thật |
| `contracts/domain/generate.mjs` | Nguồn sinh schema, OpenAPI, routes và fixture; không sinh implementation |

## Luồng từng chức năng hiện tại

| Ví dụ | Endpoint / module entry | Controller/service/repository thực tế ở Mốc 0 | Port và output | Test |
|---|---|---|---|---|
| Đăng nhập | POST `/api/v1/auth/login`; `domain/identity/index.ts` | `stub.ts` tiếp nhận sau validation; chưa có login service/repository | Chưa gọi port; 503, chưa có Session/event | `contracts.unit.test.ts` kiểm tra login stub, `foundation.unit.test.ts` kiểm tra JWT/scrypt |
| Tạo DIRECT | POST `/api/v1/conversations/direct`; `domain/conversations/index.ts` | Chưa có conversation service; chưa INSERT | 503; N2 ChatSummaryPort đã có chữ ký | Provider stub + DB unique pair test |
| Kết bạn | POST `/api/v1/friend-requests`; `domain/social/index.ts` | Chưa mutation quan hệ | 503; AccessService đã kiểm tra block/visibility từ DB | Provider + PostgreSQL access tests |
| Tạo nhóm | POST `/api/v1/groups`; `domain/groups/index.ts` | Chưa tạo nhóm qua HTTP; seed DB là công cụ demo riêng | 503; EventPublisher/revoke đã có interface | Provider + schema/member fixture |
| Tạo poll | POST `/api/v1/conversations/{id}/polls`; `domain/polls/index.ts` | Chưa có poll service; chưa tạo announcement thật | 503; MessageCommands nhận chung Tx đã được định nghĩa | Provider; fake port afterCommit; unique vote/FK DB |
| Calls | POST `/api/v1/calls`; `domain/calls/index.ts` | Chưa lifecycle/timeout/history worker | 503; CallSignalingStub từ chối mọi signal | Provider/schema/state fixture; DB lock constraint |

Các bảng ghi test ở trên nằm trong `server/tests/domain/`. Khi nhóm chốt baseline, N1 mới bổ sung routes/controllers/services/repositories theo module và thay handler stub bằng nghiệp vụ. Không mô tả file tương lai như đã tồn tại.

## Tx và concurrency

`Database.transaction()` mượn một connection, BEGIN → callback → COMMIT hoặc ROLLBACK → release. `Tx.query()` và `Tx.afterCommit()` không dùng được sau kết thúc. Callback rollback bị loại bỏ. Callback sau commit lỗi được báo mã `AFTER_COMMIT_FAILED`, không retry transaction đã commit; chưa có outbox nên event vận chuyển vẫn có thể mất, client phải GET lại khi reconnect theo v1.

N2 dùng cùng Tx cho createPollAnnouncement; không tự mở transaction khác. AccessRepository dùng FOR SHARE trên conversation/membership khi có Tx. Mutation membership của N1 phải khóa conversation FOR UPDATE trước, rồi sửa membership, để không cấp quyền dựa trên membership cũ. Quy tắc khóa block/user cho write transaction cần N1/N2 thống nhất ở request tích hợp; hiện chưa có write service bật.

## Security

JSON body không coerce type/không bỏ trường lạ; query được chuyển type cho limit/includeHidden. Chuỗi whitespace bị từ chối; password giữ nguyên. Scrypt N=32768/r=8/p=1, salt ngẫu nhiên; refresh/reset helper SHA-256 và token 256 bit. Không lưu token plaintext trong schema. Mọi SQL nhận dữ liệu qua placeholder. Request logging tự động tắt, không log body/header/token/driver error, trả lỗi nội bộ chung. Rate limit 100/IP/phút là cấu hình baseline một process; Mốc 1 cần limit login/reset theo account và deployment proxy tin cậy.
