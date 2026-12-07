# Điểm ghép các thành viên

## N2 — server messaging/realtime/push

Đọc `server/src/foundation/{dto,ports,db,auth}.ts`, `server/src/bootstrap/factories.ts`. Factory cần export `createMessagingModule(dependencies): Promise<MessagingModule>`; nhận db/auth/access/domain/callSignaling và trả `{ports, register, close}`. Truyền factory trực tiếp khi test hoặc cấu hình `MESSAGING_FACTORY_MODULE` bằng file URL tuyệt đối do người triển khai chọn. Không lấy đường dẫn module từ request. Không có import implementation N2 ở domain. Chữ ký này là đề xuất Mốc 0 cần N2 review.

`AccessPort.authorize(actorId,conversationId,READ|SEND|PIN|MANAGE,tx?)` trả type/memberIds/myRole. READ DIRECT giữ lịch sử khi block; SEND/PIN bị USER_BLOCKED. GROUP chỉ thành viên hiện tại; PIN/MANAGE OWNER/ADMIN. Khi thực hiện write, truyền Tx và khóa conversation theo quy ước ở ARCHITECTURE. File/message ownership và recalled do N2 kiểm tra thêm; AccessPort không nhận messageId.

`DomainPort` hiện đề xuất read-only facade `getUserPublic/getActivityPolicy`, dùng cùng AccessService. Chưa chốt thêm user lookup batch hoặc shape khác. PresencePort phải tôn trọng policy trước trả ONLINE/OFFLINE. ChatSummaryPort trả Map cho mọi ID được yêu cầu, kể cả hội thoại chưa có tin; không tạo bộ đếm unread bên N1.

MessageCommands nhận chính Tx poll service truyền vào; tạo tin POLL và đăng ký callbacks event bằng tx.afterCommit. Không commit riêng, không tự emit trước commit. EventPublisher publish/revoke trả Promise; callback chạy sau commit. N1 sẽ gọi revokeConversationAccess khi membership mất quyền và revokeSession khi logout/reset/revoke; gateway phải re-check quyền khi subscribe/download/send, tránh phụ thuộc mỗi lần revoke room. Calls stub hiện luôn 503, không được relay khi chưa được policy cho phép.

N1 đã đăng ký scripts N2 trong package.json: test:messaging, test:smoke, contracts:check, contracts:mock. Đường dẫn đề xuất ở INTEGRATION_REQUESTS; hiện chạy sẽ fail vì file chưa có, không phải test giả pass. N2 gửi dependency request để N1 cập nhật package/lock. N2 tạo migration M_0001… và không sửa D migrations đã merge.

## N3, N4, N5 — Android

`contracts/domain/openapi.json` có 46 operations và JSON Schema/fixture bên cạnh; base URL dev http://localhost:3101/api/v1. Emulator thường dùng host bridge thay localhost của emulator. Actor từ Bearer session. Client dựa error.code, Page.nextCursor opaque, UTC và nullable đúng schema. Fixture success là mục tiêu contract, không phải API đã chạy nghiệp vụ: Mốc 0 trả 503 sau auth/validation. Không chuyển sang fake âm thầm khi API thật lỗi.

N3 dùng auth/profile/social và session.revoked; N4 dùng conversations/groups/polls và call invalidate; N5 dùng Message schema N2, AccessPort chỉ dành server. Chưa có socket gateway/FCM/WebRTC trong phần N1. Toàn bộ Android root hiện tại giữ nguyên; N4 quyết định mapping/module hóa/Gradle khi nhóm review.

Calls: DTO `canControl` là projection theo session, không broadcast Call của một session cho mọi người. Event call.invited/updated chỉ mang callId/version. Call.signal chỉ tới peerSessionId sau policy, không tới room hội thoại. Worker/state/busy/session ownership sẽ làm Mốc 4 sau contract baseline calls được chốt; Mốc 0 chỉ schema/interface/migration và stub fail closed.

## Ghép baseline

Mở PR từ akhoa vào main để người khác review, nhất là producer/consumer của ports/API/DB. Ownership bootstrap hiện bị chặn vì base thiếu rules; cần nhóm review cấu hình ban đầu theo quy trình, không lấy chính PR làm nguồn cấp quyền. N1 không tạo tag/merge main. Sau tất cả baseline PR của năm người được merge và nhóm tạo baseline-v1, fetch/merge origin/main trên akhoa, kiểm tra tag nằm trong main, chạy lại checks rồi mới Mốc 1.
