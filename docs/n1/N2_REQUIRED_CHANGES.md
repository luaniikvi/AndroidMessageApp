# Thay đổi N2 cần thiết sau thử tích hợp

## Lỗi xác nhận được

### Gateway không gia hạn liveness cuộc gọi

- **File:** `server/src/realtime/gateway.mjs` (N2); `server/src/bootstrap/integrated.ts` và call lifecycle policy (N1 contract/consumer).
- **Nguyên nhân:** N1 kết thúc call ở trạng thái ACTIVE nếu signaling session không heartbeat hơn 30 giây. Gateway remote N2 chỉ xác thực socket lúc connect và không gọi `CallSignalingPort` trong khi socket còn sống.
- **Tác động:** cuộc gọi đang hoạt động bị đóng với `DISCONNECTED` sau 30 giây im lặng dù socket vẫn kết nối; user mất cuộc gọi ở background/network yên lặng.
- **Interface:** dùng callback nội bộ N1 `signalingActivity.heartbeat(actorSession, callId)`; không thêm HTTP API, Socket command, event hay bảng N2. Chỉ session được N1 chọn/ủy quyền có thể refresh heartbeat.
- **Bản sửa đề xuất:** gateway tạo timer 10 giây cho socket đã auth; callback N1 tìm call CONNECTING/ACTIVE gắn session đó và gọi heartbeat từng call; dừng timer khi disconnect; nếu heartbeat lỗi thì đóng socket. N1 heartbeat rechecks session/call state và không tăng call version.
- **Xác minh:** scenario A với N2 remote chạy flow bình thường nhưng test regression chờ 31 giây rồi sweep trả `ENDED` (fail mong đợi). Scenario B với bản sửa trả `ACTIVE` (pass). Source patch thực tế nằm trong phần N2 diff của worktree tích hợp để N2 review; không copy vào branch N1.

Đoạn triển khai đề xuất:

```js
const heartbeat = signalingActivity
  ? setInterval(() => {
      void signalingActivity(actor).catch(() => s.disconnect(true));
    }, 10_000)
  : null;
heartbeat?.unref();
s.on("disconnect", () => clearInterval(heartbeat));
```

Callback host chỉ gọi N1 port cho những call CONNECTING/ACTIVE có `caller_session_id` hoặc `callee_session_id` bằng session socket. Không nhận call ID từ client cho heartbeat và không cập nhật call thuộc session khác.

## File N2/ngoài ownership cần review khi merge

| File/nhóm | Nguyên nhân/rủi ro | Hành động đề xuất |
|---|---|---|
| `server/src/realtime/gateway.mjs` | Thiếu heartbeat; đây là owner N2 | Áp dụng heartbeat và test timer/disconnect/selected session |
| `server/src/messaging/index.mjs` | Standalone host cần dùng composition root, shared transaction, auth/error handler chung, actor recheck, lifecycle drain | Giữ host API nội bộ ổn định; nhận `integrated` mode, dùng transaction được inject, không cài auth/error lặp; chờ N2 review contract adapter |
| `server/src/messaging/signal.ts` | NodeNext host cần import typed module bằng đuôi `.js` | Dùng import `.js` để runtime TS/NodeNext tương thích |
| `server/tests/messaging/postgres.mjs` | N2 test runner cần PostgreSQL test DB an toàn trong môi trường tích hợp | Chỉ tạo/xóa DB ngẫu nhiên con khi `TEST_DATABASE_URL` trỏ tên test cho phép; giữ embedded PostgreSQL khi chạy độc lập |
| `server/src/messaging/ports.ts`, messaging contracts/fixtures, messaging migrations, push implementation, N2 docs/tests | Đúng ownership N2; không phải thay đổi N1 | Giữ trong PR N2, chạy N2 tests/contracts/migrations; không chép sang branch N1 |
| `app/**`, `gradle/**`, `.idea/**` trên remote N2 diff | Không thuộc ownership N2 server theo phân công | Không merge cùng PR N2 server; tách chuyển cho N4/N5 reviewer/branch thích hợp hoặc giữ lại đến khi owner chấp thuận |

## Test N2 bắt buộc sau khi sửa

1. `npm ci --prefix server/src/messaging`.
2. `npm --prefix server/src/messaging run typecheck`.
3. `npm --prefix server/src/messaging run contracts:check`.
4. `npm --prefix server/src/messaging test` và PostgreSQL mode (`N2_TEST_POSTGRES=1 npm test` trong package; CI tương ứng).
5. Combined `npm run check:server` trên N1+N2 merge candidate.
6. Thêm regression Socket.IO call ACTIVE: auth session A, bắt đầu/accept call, keep socket connected >30s, chạy/supersede timeout sweep, xác nhận call vẫn ACTIVE; disconnect socket, sau timeout xác nhận kết thúc DISCONNECTED.
7. Kiểm session bị revoke thì timer dừng khi socket disconnect, không gia hạn call; session thua accept/third party không heartbeat call.
8. Poll create transaction lỗi không lưu poll/message và không phát event; file ownership/role, unread/read, receipt monotonicity, call push scope, revoke room/session.

Các test hiện có xác minh 6 messaging scenarios độc lập và combined flow trọng yếu; chưa có bằng chứng smoke riêng mọi 16 API N2, nên bổ sung operation coverage theo contract trước nghiệm thu đầy đủ.

## Những điểm N2 cần xác nhận với N1

- Chấp nhận heartbeat callback nội bộ hiện có, chu kỳ 10 giây và ngưỡng mất signaling 30 giây.
- Composition root dùng một Fastify app, Authenticator/error handler, PostgreSQL pool và transaction N1; không đăng ký lại auth/error handler trong plugin tích hợp.
- AccessPort được gọi trong transaction của thao tác ghi; `assertActor` kiểm session sau shared advisory lock.
- `MessageCommands` đăng ký event qua `tx.afterCommit`; throw phải rollback cả poll và message.
- Migrations `M_0001_messages` phụ thuộc `D_0002_conversations` và `D_0003_social_polls`; không sửa migration đã áp dụng.
- File Android trong remote N2 diff được bỏ/tách qua đúng owner, không coi là N2 server code.

## Prompt gửi thành viên N2

```text
Bạn sở hữu branch feat/server-messaging. Hãy review N2_REQUIRED_CHANGES.md trong docs/n1 (được gửi kèm) và sửa chỉ các file thuộc ownership N2; không sửa domain/calls, N1 foundation/bootstrap, không đổi API/contract chung hoặc Android.

Blocker tái hiện được: khi call ở ACTIVE và Socket.IO signaling socket vẫn kết nối nhưng không gửi tín hiệu >30 giây, N1 timeout kết thúc call DISCONNECTED vì gateway hiện chưa gọi CallSignalingPort heartbeat. Thêm heartbeat nội bộ 10 giây cho session đã xác thực, chỉ gia hạn các call CONNECTING/ACTIVE gắn chính session đó; dừng khi disconnect/revoke; không nhận callId từ client và không gia hạn session thua accept.

Giữ một Fastify/DB/Tx/auth/error lifecycle khi N2 được host bởi N1. Review adapter changes trong integrated worktree: N2 host có integrated mode, transaction được inject, assertActor trong transaction, đóng gateway timers/presence task trước close. Đồng bộ import TypeScript NodeNext, và đảm bảo PostgreSQL tests chỉ tạo/xóa DB tạm có tên allowlist khi chạy cùng N1. Không copy implementation N2 vào branch N1.

Thêm regression test chờ >30 giây với socket còn sống (call phải ACTIVE), disconnect rồi chờ timeout (phải ENDED/DISCONNECTED), session revoke, session không được chọn, người thứ ba, và event/revoke không lọt room. Giữ test không dùng email/FCM/TURN thật. Chạy typecheck, contracts:check, 6 messaging tests, PostgreSQL mode, rồi combined check:server trên merge candidate. Báo cáo riêng Git merge conflict, build, runtime, contract và nghiệp vụ; ghi test nào chưa chạy. Kiểm tra diff ownership để app/**, gradle/**, .idea/** được tách cho owner Android. Không push/force nếu chưa được chủ branch cho phép; không sửa main.
```
