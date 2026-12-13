# Kế hoạch triển khai N4

> **Kế hoạch lịch sử (snapshot 08/12/2026).** `README_N4.md` từng thuộc phạm vi N4 nhưng đã bị người dùng xóa có chủ đích; không khôi phục. Hướng dẫn hiện hành: [README gốc](../../README.md), [ARCHITECTURE](../ARCHITECTURE.md).

## Baseline đã kiểm tra

- Hợp đồng chính thức: `D:\Hop_dong_tich_hop_v1.md`, đọc đủ 512 dòng, ngày 07/12/2026.
- Repository branch ban đầu `hngoc`, HEAD `86fc6da`, working tree sạch.
- Một module `app`, Java 11, minSdk 30, compile/target 37, AGP 9.5.2, Gradle 9.6.0. Không nâng cấp các phiên bản này.
- Material3 DayNight, RecyclerView, Room, DataBinding và ViewBinding đã có.
- Chưa có README, AGENTS.md, backend, OpenAPI, shared Java ports, DI container hoặc route registry.
- Code hiện tại dùng Room cục bộ. ConversationModel không phải DTO Conversation trong hợp đồng; không tái sử dụng để giải mã API.
- MainActivity/ConversationAdapter đang mở MessageActivity trực tiếp. Giữ nguyên baseline này cho đến khi thống nhất bootstrap; không thay code chat, login, friend, database.
- Không có skill Android Native, thiết kế mobile hoặc WebRTC trong danh sách skill cài đặt. Không dùng skill web để thay thế XML.

## Quyền sở hữu

| Thành viên | Phần sở hữu | Cách phối hợp |
|---|---|---|
| N1 | Backend domain, group, poll, call lifecycle, DB domain | Cung cấp API/fixture/provider tests, ICE config và TURN |
| N2 | Backend messaging, storage, gateway, FCM, signaling | Relay đúng session; upload attachment GROUP_AVATAR |
| N3 | Android foundation, account, session, HTTP, dispatcher, theme | Duyệt shared contracts, dependencies, manifest và injection |
| N4 | Conversations, Groups, Polls, Picker, Calls, N4 navigation/media | Chỉ thêm feature code, resource n4_, test và tài liệu N4 |
| N5 | Chat, message UI, Socket.IO implementation | Inject RealtimeClient; nhận Navigator Chat và picker result |

## Danh sách vùng được phép sửa

- `app/src/main/java/com/example/androidmessageapp/feature/conversations/**`
- `app/src/main/java/com/example/androidmessageapp/feature/groups/**`
- `app/src/main/java/com/example/androidmessageapp/feature/polls/**`
- `app/src/main/java/com/example/androidmessageapp/feature/calls/**`
- `app/src/main/java/com/example/androidmessageapp/feature/n4/**` (composition và tiện ích chỉ dùng N4)
- `app/src/main/res/**/n4_*`, `res/values/n4_*.xml`, `res/values-night/n4_*.xml`
- Test, fixture N4, `README_N4.md`, `docs/n4/**`.

Shared contracts, app Gradle, manifest và factory inject tối thiểu đã được người dùng duyệt theo INTEGRATION_PROPOSAL.md trước khi triển khai. Không sửa file nghiệp vụ hiện có của N1/N2/N3/N5, không commit/push.

## Thứ tự triển khai và tiêu chí kiểm tra

0. Kiểm tra baseline build; định nghĩa model N4 theo contract; validation Unicode, permissions, version/idempotency/event dedup; unit tests.
1. XML dùng theme hiện tại, ViewBinding, khoảng cách 4/8/12/16/24/32dp, vùng chạm >=48dp, trạng thái tải/rỗng/lỗi; ánh xạ lỗi theo code.
2. Conversation list/hidden/search debounce/cursor/prefs/direct/picker; giữ thứ tự server và unreadCount; generation token bỏ response trễ.
3. Group create/details/member paging/add/remove/role/owner/leave/avatar qua shared attachment; khóa retry bằng cùng clientRequestId.
4. Create/detail/vote/close poll; 2–10 phương án, version guard; không viết message POLL UI.
5. Call UI/history/incoming; canControl, stale version, expiry, dedup socket/push, permission và rotation.
6. WebRTC MediaEngine, SDP/ICE buffer/negotiation, ICE API, foreground service, routing và cleanup. Chỉ bắt đầu capture sau user action và permission hợp lệ.
7. Integration repository qua shared ports, invalidate/reconnect/session/access cleanup, review an toàn và race.
8. Unit/consumer contract tests, build/lint, kiểm tra diff; ghi riêng test thật chưa chạy.

## Quy tắc kiến trúc

UI → ViewModel/LiveData → Repository → HttpTransport. Repository nghe RealtimeClient; không tạo socket mới. Injection qua constructor và feature factory do host cung cấp; route registration chỉ một lần. Call controller có lifecycle dài hơn Activity, không tạo PeerConnection khi rotation. Demo factory tách biệt integration factory; không mặc định fake trong production.

Không có bằng chứng backend đã chạy. Fake không thay provider/integration/media test trên hai thiết bị.
