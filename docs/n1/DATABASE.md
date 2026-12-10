# Database và migration

Phương án B ngày08/12/2026: hiện18 bảng domain; D_0001–4 giữ nguyên như đã push, D_0005/D_0006 bổ sung bên dưới. Service đã thực thi transaction/owner/member/poll/call policy, không còn stub nghiệp vụ.

Development: `chianv_n1_dev`, server 3101, PostgreSQL host port riêng 54311. Test admin: `chianv_n1_test`. Mỗi DB test case tạo DB tạm tên `chianv_n1_test_<UUID hex>` rồi chỉ xóa DB tạm chính nó đã tạo; không drop/reset DB gốc hoặc DB nhóm. Test cần quyền CREATEDB trên PostgreSQL local/CI riêng. Chưa tạo bất kỳ bảng messaging nào.

```mermaid
erDiagram
  users ||--|| credentials : password
  users ||--o{ sessions : owns
  users ||--o{ password_resets : requests
  users ||--|| user_privacy : configures
  users ||--o{ friend_requests : sends_receives
  users ||--o{ friendships : pair
  users ||--o{ blocks : actor_target
  users ||--o{ conversations : creates
  conversations ||--o{ memberships : contains
  users ||--o{ memberships : joins
  memberships ||--o| conversation_preferences : configures
  conversations ||--o{ polls : contains
  users ||--o{ polls : creates
  polls ||--o{ poll_options : offers
  polls ||--o{ poll_votes : receives
  poll_options ||--o{ poll_votes : chosen
  users ||--o{ poll_votes : votes
  conversations ||--o{ calls : history
  users ||--o{ calls : caller_callee
  sessions ||--o{ calls : caller_callee_session
  calls ||--o{ call_user_locks : busy
  users ||--o| call_user_locks : locks
  users ||--o{ list_snapshots : owns_cursor
  calls ||--o| call_signaling_state : transient_metadata
```

## Bảng và khóa

| Bảng `domain.*` | Mục đích, PK, FK và constraint |
|---|---|
| users | UUID PK; email lower/trim UNIQUE; displayName 1–50; bio <=200; avatar UUID chưa FK sang N2 |
| credentials | user_id PK/FK users; password_hash; không plaintext |
| sessions | UUID PK, user FK, unique refresh_token_hash, refresh expiry/revoked; unique(id,user_id) để calls kiểm tra session đúng user |
| password_resets | UUID PK, user FK, token hash unique, expiry/used; confirm khóa row, kiểm one-use/expiry và thu hồi session |
| user_privacy | user PK/FK, visibility enum và activityVisible |
| friend_requests | UUID PK; from/to users FK; cấm self; partial unique cặp chuẩn hóa khi pending |
| friendships | PK(user_low,user_high), hai user FK, CHECK low<high |
| blocks | PK(actor_id,target_id), user FK, cấm self |
| conversations | UUID PK; DIRECT/GROUP; unique direct_pair_key; GROUP có name/clientRequestId/fingerprint; actor+clientRequestId unique |
| memberships | PK(conversation_id,user_id), hai FK; role nullable cho DIRECT; joined/left; partial unique tối đa một OWNER hiện tại |
| conversation_preferences | PK(conversation_id,user_id) đồng thời composite FK membership; pinned/hidden/muted riêng actor |
| polls | UUID PK; conversation và creator FK; question; version>=1; unique creator+clientMessageId/fingerprint |
| poll_options | UUID PK, poll FK; vị trí 0–9 unique/poll; unique(poll_id,id) cho FK vote |
| poll_votes | PK(poll_id,user_id); FK poll,user; composite FK(poll_id,option_id) cấm option khác poll |
| calls | UUID PK; conversation/user/session FK; mode/state/reason checks; caller+clientRequestId unique; fingerprint; version/timestamps; không SDP/ICE/media |
| call_user_locks | user_id PK/FK; call_id FK; unique user busy; service tạo hai khóa/xóa theo callId cùng Tx, worker thu hồi lock call ENDED |
| list_snapshots | UUID PK; actor FK; scope(query), ordered_ids uuid[], expires_at; TTL5phút; cursor không chứa hồ sơ |
| call_signaling_state | call_id PK/FK; negotiation/retired UUIDs, signal hash JSON, answered/rate window/count; không SDP/ICE; xóa khi ENDED |

`public.schema_migrations(id,checksum,applied_at)` là ledger chung của runner. ID/timestamp thực thể dùng UUID/timestamptz. Không cascade xóa lịch sử. Những constraint liên bảng như đúng một OWNER của nhóm active, đủ hai member DIRECT, giới hạn 100, 2–10 options, timeout và hai busy lock phải được service thực thi trong transaction ở mốc tương ứng; Mốc 0 không tuyên bố DB CHECK tự giải quyết hết.

## Thứ tự migration

| ID | Dependency |
|---|---|
| D_0001_identity | [] |
| D_0002_conversations | D_0001_identity |
| D_0003_social_polls | D_0001_identity, D_0002_conversations |
| D_0004_calls | D_0001_identity, D_0002_conversations |
| D_0005_pagination | D_0001–4 |
| D_0006_call_signaling | D_0004_calls, D_0005_pagination |

Mỗi thư mục chứa `migration.json` và `up.sql`. Runner đọc cả domain/messaging, phát hiện ID trùng, metadata sai, dependency thiếu/vòng; DFS thứ tự ID ổn định. SHA-256 gồm metadata + SQL; chuẩn hóa CRLF thành LF để clone Windows/Linux không gây checksum giả. Mọi thay đổi nội dung còn lại đều bị phát hiện. Advisory lock `(713101,1)` trên connection riêng giữ suốt lượt chạy; migration + ledger chung một transaction. Các migration hiện tại chỉ có SQL cho phép transaction; migration tương lai dùng CREATE INDEX CONCURRENTLY cần thống nhất cơ chế trước, không tự chạy ngoài transaction.

Không sửa migration đã merge; dùng D_0005 trở đi. N2 thêm M_0001… theo contract, FK tới domain do migration bảng con N2 sở hữu. Chưa tạo messaging thư mục để làm thay N2. Test runner từ DB rỗng và tập migration thật đọc từ Git `origin/main`; hiện main không có migration nên test upgrade bảo toàn sentinel public, chưa thể chứng minh nâng cấp dữ liệu domain từ một release cũ có thật.

Seed ở `scripts/db/demo.ts`/`seed.ts`: bốn user email `.invalid`, charlie chặn outsider, DIRECT rỗng, nhóm OWNER/ADMIN/MEMBER, poll hai lựa chọn. Password nhận qua DEMO_PASSWORD, hash scrypt; seed lại không đổi hash có sẵn. Seed CLI chỉ chấp nhận chianv_n1_dev, không tự migrate/drop DB.
