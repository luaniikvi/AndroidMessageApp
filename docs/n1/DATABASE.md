# Cấu trúc PostgreSQL

[server/schema.sql](../../server/schema.sql) định nghĩa 18 bảng trong `domain` và 11 bảng trong `messaging`. Các chỉ mục nằm cạnh bảng tương ứng.

Development: `messaging_dev`, server 3101, PostgreSQL host port riêng 54311. Test admin: `messaging_test`. Mỗi DB test case tạo DB tạm tên `messaging_test_<UUID hex>` rồi chỉ xóa DB tạm chính nó đã tạo; không drop/reset DB gốc hoặc DB nhóm. Test cần quyền CREATEDB trên PostgreSQL local/CI riêng.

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

Service kiểm tra các quy tắc liên bảng trong giao dịch, gồm số thành viên, quyền chủ nhóm, số lựa chọn của bình chọn và khóa cuộc gọi.

## Khởi tạo

Từ thư mục `server`, đặt `DATABASE_URL` trỏ đến PostgreSQL bằng tài khoản chủ sở hữu và chạy `npm run db:migrate` trước khi bật API. Lệnh này đọc toàn bộ `schema.sql`, tạo bảng và ghi một dòng vào `public.schema_migrations` trong cùng giao dịch. Khóa giao dịch PostgreSQL ngăn hai tiến trình khởi tạo đồng thời.

Chạy lại sẽ kiểm tra SHA-256 của file sau khi chuẩn hóa xuống dòng. Nếu checksum khớp với bản `schema.sql` ngay trước khi có username, lệnh bổ sung cột `domain.users.username` và cấp tên duy nhất cho từng tài khoản trong cùng giao dịch. Người dùng có thể đổi tên này trong hồ sơ. Với checksum khác hoặc lịch sử migration cũ, lệnh dừng và giữ nguyên dữ liệu.

Seed ở `scripts/db/demo.ts`/`seed.ts`: bốn user email `.invalid`, charlie chặn outsider, DIRECT rỗng, nhóm OWNER/ADMIN/MEMBER, poll hai lựa chọn. Password nhận qua DEMO_PASSWORD, hash scrypt; seed lại không đổi hash có sẵn. Seed CLI chỉ chấp nhận messaging_dev, không tự migrate/drop DB.
