# Kiến trúc N1 theo phương án B

> **Tài liệu lịch sử (snapshot trước T14).** Các đề xuất `signalingActivity`/heartbeat bên dưới đã được gateway runtime hiện thực hóa; xem [ARCHITECTURE hiện hành](../ARCHITECTURE.md) và [README gốc](../../README.md). Không dùng tài liệu này thay trạng thái hiện tại.

Giữ Fastify/TypeScript strict/node-postgres/scrypt/jose. Một server và một PostgreSQL, domain N1/messaging N2. Không ORM/microservice, không đọc/ghi bảng messaging, không đổi Android.

```mermaid
flowchart TD
  Client[Android hoặc Postman] --> HTTP[Fastify app.ts]
  HTTP --> Auth[JWT + live session DB]
  Auth --> Validate[JSON Schema]
  Validate --> Handler[module.ts + module/index.ts]
  Handler --> Service[Domain service]
  Service --> Repo[Repository SQL]
  Repo --> DB[(PostgreSQL domain)]
  Service --> Ports[N2 ports]
  Ports --> N2[Messaging / Realtime / Push]
  Service --> Reply[DTO + success envelope]
```

## Request lifecycle và từng tầng

main.ts đọc config, kiểm tra DB, sweep calls tồn đọng, chạy worker1s/listen3101. app.ts ghép dependency. foundation/http.ts xác thực trước validation, lấy actor từ JWT/session, map error envelope. domain/module.ts dùng manifest/schema để đăng ký handler theo method/path; module index chỉ lấy actor/body/params. Service quyết định policy/transaction/idempotency, repository chứa SQL. DTO không có password/session nội bộ/email người khác.

| Ví dụ | Handler → service/repository/bảng → port/output → test |
|---|---|
| Login | identity/index.ts → IdentityService.login, IdentityRepository.byEmail, users/credentials/sessions → JWT/Session → identity.integration.test.ts |
| Profile | identity/index.ts → profile/privacy, users/user_privacy → AttachmentPort/UserSelf/Privacy → identity/security.integration.test.ts |
| Kết bạn | social/index.ts → send/action, SocialRepository, friend_requests/friendships/blocks → AccessPort/FriendRequest → social-groups-polls.integration.test.ts |
| DIRECT | conversations/index.ts → direct/project, ConversationRepository, conversations/memberships/preferences → ChatSummaryPort/AccessPort, Conversation + invalidate → identity.integration.test.ts |
| Group | groups/index.ts → create/add/owner/leave, GroupRepository, memberships/conversations → AttachmentPort/ChatSummaryPort/EventPublisher, Member/Conversation → social-groups-polls/security.integration.test.ts |
| Poll | polls/index.ts → create/vote/close, PollRepository, polls/options/votes → MessageCommands cùngTx, poll/message/poll.updated → social-groups-polls/security.integration.test.ts |
| Call | calls/index.ts → CallService/CallRepository/policy/signaling/ice, calls/locks/signaling metadata → EventPublisher/TURN HMAC, Call/call.invited/updated → calls.integration/call-races.integration/calls.unit.test.ts |

Các đường dẫn module trong bảng ở server/src/domain; tests ở server/tests/domain. Avatar được gán mã file đã upload qua port, không có upload N1.

## Dependency injection

```mermaid
flowchart LR
  Root[Composition root] --> D[DomainDependencies]
  Root --> Factory[N2 createMessagingModule]
  D --> Real[DB/auth/access/calls]
  Factory --> Ports[Summary/MessageCommands/Attachment/Presence/Events]
  Ports --> D
  Test[Test hoặc demo entry] --> Fake[runtime-ports test adapter]
  Fake --> Factory
```

Giữ chữ ký port hiện tại; thêm signalingActivity? nội bộ optional cho heartbeat trong factory, IR09 cần N2 review. Production không inject fake. Thiếu N2: dependent writes trả503 trước mutation; đọc summary/avatar/presence báo503 qua port. Auth/profile không phụ thuộc vẫn dùng DB thật. Reset request luôn accepted để không lộ email; delivery lỗi/missing báo AFTER_COMMIT_FAILED, token không log/trảHTTP. Test/demo chọn adapter rõ ràng.

## Transaction và afterCommit

```mermaid
sequenceDiagram
  participant H as Handler
  participant S as Service
  participant D as Database
  participant N as N2 port
  H->>S: actor + validated DTO
  S->>D: BEGIN + write gate + session recheck
  S->>D: row locks + domain SQL
  S->>N: createPollAnnouncement(same Tx)
  N->>D: SQL + afterCommit callbacks
  S->>D: COMMIT then release
  D->>N: flush callbacks/events
  D-->>S: result
  S-->>H: DTO
```

mutate() lấy advisory lock (713101,2) độc quyền cho write N1, recheck session. AccessPort(tx) lấy cùng lock shared; N2 phải dùng cùng Tx để không race membership/block. Conversation/poll projection giữ shared gate suốt DTO. Group khóa conversation; call khóa user ID tăng dần và call row; poll khóa row. Giải pháp đơn giản, **serialize writes N1**, cần review thông lượng/lock order N2 trước tích hợp; chưa coi là thiết kế nhóm đã phê duyệt.

Rollback loại callbacks; callback hoặc reporter lỗi sau commit không biến thành rollback/retry thao tác đã lưu. Chưa có outbox/retry bền vững: event/email có thể mất khi transport lỗi, log mã lỗi và client GET lại; provider email cần retry riêng. Fake MessageCommands chỉ ghi record sau commit, có fail/deny/conflict; không tạo bảng messaging.

## Pagination

foundation/pagination.ts giữ ordered UUID snapshot trong domain.list_snapshots TTL5phút; cursor AES256-GCM gồm snapshotId/offset, DB ràng buộc actor/scope(query). Snapshot giữ thứ tự pinned/activity khi có tin mới; mỗi trang đọc lại membership/privacy/hidden, không trả quyền cũ. Cursor sai actor/query/hết hạn/tamper trả400 INVALID_CURSOR. Không tính unread. TTL/storage là quyết định nội bộ có thể thay, IR11 chờ N2/N4 review.

## Calls

```mermaid
stateDiagram-v2
  [*] --> RINGING: create + two busy locks
  RINGING --> CONNECTING: first callee session accepts
  RINGING --> ENDED: 45s MISSED / reject / cancel
  CONNECTING --> ACTIVE: both sessions connected
  CONNECTING --> ENDED: 30s CONNECTION_FAILED / end
  ACTIVE --> ENDED: hangup / signaling lost over 30s
  RINGING --> ENDED: block or session revoke
  CONNECTING --> ENDED: block or session revoke
  ACTIVE --> ENDED: block or session revoke
  ENDED --> [*]
```

Worker startup/mỗi1s quét deadline/revoked/block/membership, kết thúc cùngTx/gỡlock theo callId. Signaling lưu negotiationIDs/dedup hash/rate, không SDP/ICE; xóa metadata khi end. Caller OFFER/callee ANSWER, negotiation mới loại cũ, ICE đúng negotiation, server suy ra peerSessionId. Heartbeat N2 đề xuất mỗi<=10s; chưa có gateway thật thì ACTIVE có thể hết30s theo policy. History không thêm duration field: UI tính từ connectedAt/endedAt,0 nếu chưa ACTIVE. TURN TTL300s (config tối đa600), không cấp third-party/session thua/ENDED. WebRTC/relay/media không thuộc N1.
