# Tương thích tích hợp N1 ↔ N2

## Ranh giới theo hợp đồng

N1 là owner `server/src/bootstrap/**`, `server/src/foundation/**`, `server/src/domain/**`, `server/migrations/domain/**`, `server/tests/domain/**`, `server/package*`, `server/Dockerfile`, `contracts/common/**`, `contracts/domain/**`, `contracts/fixtures/domain/**`, server CI, `infra/**`, `scripts/db/**` và `docs/n1/**`. N2 sở hữu `server/src/messaging/**`, `server/src/realtime/**`, `server/src/push/**`, `server/migrations/messaging/**`, `server/tests/messaging/**`, messaging contracts/fixtures, mock/contracts CI và `docs/n2/**`.

N1 kiểm quyền và session; N2 kiểm quyền tin/file trong transaction qua `AccessPort`. `ChatSummaryPort` sở hữu last message/unread ở N2. N1 không đọc/ghi bảng messaging. Poll của N1 gọi `MessageCommands.createPollAnnouncement` trong cùng `Tx`; event chỉ publish afterCommit. Attachment, presence, events và call signaling đi qua port. Migration graph đặt `M_0001` sau `D_0002`/`D_0003`, các M tiếp theo sau `M_0001`, calls ở `D_0004`.

## Ma trận ranh giới

| Ranh giới | Owner và interface | Kết quả kiểm tra | Còn cần làm |
|---|---|---|---|
| Authentication/Authorization | N1 `Authenticator`, `AccessPort`; N2 xác thực request/socket và gọi access đúng transaction | Shared HTTP + socket flow pass ở candidate B; unauthenticated/outsider, block, membership revoke test pass | N2 giữ session recheck trong mutation transaction; không dùng handshake làm quyền duy nhất |
| `AccessPort` | N1 `authorize(READ/SEND/PIN/MANAGE, tx?)`, privacy/user projection | N2 host dùng access adapter N1; test file/message và người ngoài pass | Giữ role/error mapping và `Tx` đồng bộ; thay đổi interface cần producer/consumer review |
| `MessagingFactory` / lifecycle | N1 factory contract; N2 cung cấp host/register/close; N1 adapter nạp host động trong composition root | Typecheck/build + combined server pass khi `createMessagingHost` được đăng ký | Dùng adapter trong bootstrap N1; dừng socket/host theo lifecycle Fastify, không mount auth/error handler lần hai |
| `ChatSummaryPort` | N2 trả summary mọi conversation ID, kể cả rỗng; N1 chỉ ghép metadata | Conversation summary/unread được kiểm trong combined PostgreSQL flow | Không tạo unread hoặc projection song song trong N1 |
| `MessageCommands` | N2 tạo POLL message bằng cùng `Tx` và trả `Message` | Poll HTTP integration và rollback test pass; event không phát khi rollback | N2 phải tiếp tục throw transaction error; no afterCommit on rollback |
| `AttachmentPort` | N2 storage/assignment; N1 yêu cầu purpose/actor/conversation | Test upload, đọc file theo quyền và permission pass trong combined server | External object storage chưa kiểm; production bytes hiện là storage N2/PostgreSQL, không tuyên bố dịch vụ ngoài |
| `PresencePort` / EventPublisher | N2 gateway; N1 privacy policy và domain event | Socket online/activity/privacy, poll/group event, session revoke được test | Durable outbox/retry chưa có; reconnect tải bù là cơ chế hiện tại |
| `CallSignalingPort` | N1 xác thực participant/session/negotiation và chọn peer; N2 relay qua socket | Signal relay đúng peer pass; raw N2 không heartbeat nên ACTIVE timeout sau 30s; patch B pass 31s regression | N2 gọi heartbeat cho session được chọn mỗi 10s; chi tiết ở N2_REQUIRED_CHANGES |
| Database transaction | N1 Foundation `Tx`/afterCommit; N2 cần dùng chung transaction ở poll và recheck session | Poll/message atomicity và revoke flows pass trong combined test | Duy trì thứ tự lock chung, xem lock gate hiện tại trước tăng tải production |
| Poll announcement | N1 polls/options; N2 message POLL trong cùng Tx | Tạo poll, history, rollback được kiểm bằng PostgreSQL | N2 không sở hữu poll rules/DB domain |
| Session revocation | N1 commit revoke/call termination, sau đó publish/disconnect qua N2 | Logout/revoke socket được kiểm trong end-to-end suite | FCM thật và thiết bị nền chưa được kiểm |
| Migration ordering | N1 runner/`D_*`, N2 `M_*` metadata | Combined migration clean + upgrade và N1 clean/upgrade test pass | Không sửa migration đã áp dụng; đảm bảo base có đúng migrations trước merge |
| HTTP/Socket.IO contract | N1 common envelope/domain schema; N2 message schema/events | `contracts:check`, N2 typecheck và HTTP/socket integration pass | Không có test device Android; test chưa chứng minh mọi 16 operation N2 end-to-end |
| API/event ownership | N1 domain/call/poll, N2 message/file/receipt/presence/push/signaling transport | `conversation.updated`, membership/poll, message/receipt/call targeted events test pass | N2 branch có thêm Android files ngoài ownership; tách/đưa đúng owner trước khi merge N2 |
| Bootstrap/dependencies/config | N1 bootstrap, server package, Dockerfile, infra | N1 Docker build pass; integrated Docker image build/test pass trong server worktree | Email, FCM, TURN external config cần môi trường thật |

## N1 corrections

1. Error handler chung nhận mã/status plugin Fastify N2 và đóng gói về error envelope v1, thay vì đổi lỗi dependency thành lỗi nội bộ.
2. Migration runner loại bỏ connection nếu unlock advisory lock thất bại.
3. Adapter composition dùng N1 `Tx`, AccessPort/call policy và auth chung, đồng thời không cài handler auth/error thứ hai trong N2 plugin.
4. N1 service/provider tests và 46 API smoke vẫn chạy khi N2 implementation không có.

## N2 recommendations

N2 giữ implementation và ownership messaging nguyên vẹn, chỉ bổ sung adapter/lifecycle phù hợp, heartbeat, test regression và xác nhận các file Android phụ. Đọc `N2_REQUIRED_CHANGES.md` để lấy hướng sửa và prompt gửi N2.
