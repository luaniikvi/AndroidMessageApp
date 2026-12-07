# N4 — Conversations, Groups, Polls, Navigation và Calls

Module Android Java/XML được bổ sung vào repository hiện có, theo `D:\Hop_dong_tich_hop_v1.md` (512 dòng). Nhánh bàn giao: `hngoc`. Kết quả và giới hạn nghiệm thu được ghi trong các báo cáo QA bên dưới.

**Kiểm thử điện thoại thật 08/12/2026:** [DEVICE_QA_REPORT.md](docs/n4/DEVICE_QA_REPORT.md). Đã sửa Back icon Light Mode, system bars màn gọi và poll dài bị mất phương án khi landscape. Bản sửa đã cài lên máy: **16/16 test Android N4 PASS**, 38 test JVM PASS, Debug/Release build PASS, Lint0 error/29 warning/3 note. Phần gọi hai thiết bị và media thật được hoãn theo yêu cầu.

**Final QA 08/12/2026:** [báo cáo review đầy đủ](docs/n4/FINAL_QA_REVIEW.md), [52 cảnh báo Lint](docs/n4/LINT_FINAL_REVIEW.md) và [sổ kiểm tra 116 file](docs/n4/FILE_REVIEW_LEDGER.md). Debug/Release/test APK build PASS, 38 test JVM PASS (37 N4 + 1 baseline), Lint 0 error/29 warning/3 hint; giảm 23 warning N4. Kết quả runtime Android và giới hạn được ghi riêng trong [QA_REPORT.md](docs/n4/QA_REPORT.md).

## Trạng thái bàn giao

- Đã có source cho UI, ViewModel/LiveData, ListAdapter/DiffUtil, repository HTTP, DTO decoder, cursor, idempotency, realtime invalidation, picker, group, poll, call history, incoming verification, foreground service và WebRTC MediaEngine.
- Demo nằm trong `src/debug`; dùng cùng repository/DTO/HTTP contract nhưng transport và media giả. Không gọi backend, không truy cập Room hoặc tài khoản thật.
- Integration dùng `N4Graph.integration(...)`, luôn chọn `WebRtcMediaEngine`. Không tự fallback sang fake khi thiếu dependency hoặc backend.
- Code production đã biên dịch với dependency WebRTC thật. UI đã có kiểm thử trên một điện thoại như báo cáo ở trên. **Chưa nghiệm thu audio/video thực, TURN, FCM/background provider và toàn bộ quyền hệ thống.** Test Demo không chứng minh media thật đã hoạt động.
- MainActivity, LoginActivity, MessageActivity, adapter/Room cũ và theme chung được giữ nguyên. Để màn hình N4 xuất hiện trong luồng đăng nhập chính, N3 phải inject graph và mở route `Conversations` qua Navigator của nhóm.

## Build trong Android Studio

1. Mở `D:\AndroidMessageApp` bằng Android Studio, chờ Gradle Sync.
2. Giữ cấu hình hiện tại: AGP 9.5.2, Gradle 9.6.0, compile/target SDK 37, minSdk 30, source/target Java 11. Gradle daemon dùng toolchain 25 đã có trong repository. Không đổi Java source sang 25.
3. SDK hiện được cấu hình trong `local.properties` tới `D:\Android\Sdk`. Đây là file local, không commit.
4. Chạy kiểm tra từ PowerShell:

```powershell
.\gradlew.bat :app:assembleDebug :app:assembleDebugAndroidTest :app:testDebugUnitTest :app:lintDebug :app:assembleRelease --console=plain
```

Hoặc dùng `docs/n4/verify.ps1`. APK debug: `app/build/outputs/apk/debug/app-debug.apk`. APK release hiện là unsigned theo cấu hình cũ; không dùng để phát hành khi chưa có signing của nhóm.

## Chạy Demo Mode

1. Chọn biến thể `debug`; cài APK debug vào emulator hoặc thiết bị Android >=30.
2. Mở launcher **N4 Demo**. Launcher đăng nhập cũ vẫn còn nguyên.
3. Trong Android Studio có thể chọn Launch: Specified Activity → `com.example.androidmessageapp.feature.n4.demo.N4DemoActivity`.
4. Có thể mở bằng adb:

```powershell
D:\Android\Sdk\platform-tools\adb.exe shell am start -n com.example.androidmessageapp/.feature.n4.demo.N4DemoActivity
```

Trang demo có các lối vào Trò chuyện, poll mở/đóng, lịch sử gọi, picker và mô phỏng incoming. Trong danh sách, nút tùy chọn của từng hàng mở ghim/ẩn/tắt thông báo, nhóm, poll, gọi thoại/video và lịch sử. Tạo nhóm/trò chuyện mới nằm trong menu toolbar.

Fixture tiếng Việt có DIRECT, nhóm OWNER/ADMIN/MEMBER, unread do fixture server cấp, pinned/muted/hidden, hội thoại rỗng, poll mở/đóng, cuộc gọi nhỡ/từ chối/đã kết thúc và đầy đủ các state/reason. File duy nhất: `app/src/debug/assets/n4/fixtures.json`, cũng được dùng làm resource cho consumer test.

Cuộc gọi demo hiển thị nhãn **Media mô phỏng**. Người dùng vẫn đi qua runtime permission thật; FakeMediaEngine không capture hay truyền media. Demo giả lập bên kia accept và media-connected để duyệt UI. Điều này không kiểm tra SDP/ICE/TURN thực tế. Upload ảnh demo chỉ trả attachment ID giả; không lưu ảnh thật.

## Kiến trúc và quyền sở hữu

```text
XML / Screen
    → ViewModel + SavedStateHandle + LiveData
    → Conversation / Group / Poll / Call repository
    → N4Api: envelope, decoding trên worker, GET single-flight, cancellation
    → HttpTransport N3

RealtimeClient N5 → N4Events (một listener/graph) → ViewModel/controller
CallController (session scope) → MediaEngine (WebRTC) + N4CallService
Navigator của host → RouteRegistry entry N4 → N4Activity
```

Các port mới ở `foundation/contracts` được tạo sau khi người dùng duyệt đề xuất tại `docs/n4/INTEGRATION_PROPOSAL.md`. Đây là interface/POJO, không phải implementation auth, HTTP hoặc Socket.IO. Kế hoạch và ma trận quyền sở hữu ở `docs/n4/IMPLEMENTATION_PLAN.md`. Danh sách từng file ở `docs/n4/FILE_INVENTORY.md`.

N4 không dùng `ConversationModel`/Room cũ để giải mã API vì chúng thiếu trường và có cấu trúc khác hợp đồng. DTO N4 là snapshot bất biến. N4 không nhập implementation login/chat/socket của N3/N5.

## N3: inject và bootstrap

Sau khi SessionProvider đã có SessionState authenticated với userId/sessionId UUID hợp lệ, tạo graph trên main thread từ các implementation của nhóm:

```java
N4Graph n4 = N4Graph.integration(
    applicationContext, sessionProvider, httpTransport, realtimeClient,
    navigator, attachmentGateway, peopleSource);
N4Feature n4Entry = N4Feature.install(applicationContext, n4, routeRegistry);
```

- `install` đăng ký đúng các route N4. Cùng một RouteRegistry không đăng ký lại ở phiên sau; entry không capture Activity. Không đăng ký route Chat của N5.
- Host phải giữ các dependency theo application/session scope, tránh inject Navigator giữ Activity đã hủy.
- HttpTransport thực thi bất đồng bộ, dùng HTTPS trong triển khai, thêm Bearer token và xử lý refresh single-flight chỉ cho TOKEN_EXPIRED. N4 không thêm Authorization, lưu token hoặc gọi refresh riêng.
- HttpTransport.Response cần giữ HTTP headers, đặc biệt Retry-After. N4 chặn request tiếp theo trong khoảng server yêu cầu, không tự retry write.
- PeopleSource là adapter tới chức năng tìm UserPublic đã có của N3, phục vụ chọn người; không triển khai lại tài khoản/bạn bè. Kết quả có Page và cursor opaque, q tối đa 100 code point.
- AttachmentGateway.uploadGroupAvatar phải dùng upload chung `POST /api/v1/attachments`, multipart `purpose=GROUP_AVATAR`, conversationId hiện tại, JPEG/PNG <=10 MiB, kiểm tra stream/MIME và trả UUID attachment. N4 PATCH nhóm sau upload. Không xây storage riêng.
- AttachmentGateway.loadAvatar phải downsample, kiểm tra quyền, hủy request khi Subscription.close(), chống callback gán nhầm ImageView đã được recycle và xóa ảnh khi mất quyền. N4 hiển thị placeholder ngay trước mỗi bind.
- Dispatcher N3 chuyển payload call.incoming/call.ended cho `n4Entry.handle(payload)`. Chỉ dispatch sau khi restore session và install N4; handler không bật media hoặc tự mở Activity từ nền.
- Khi logout/đổi phiên: gọi `N4Feature.uninstall()` trước khi xóa dependency/token. Graph cũng tự đóng khi SessionState đổi hoặc session.revoked đúng session. Host vẫn phải disconnect RealtimeClient và thu hồi session trên backend theo phần N3/N1.
- Khi mở Call từ notification sau process death, Application/session bootstrap của N3 phải restore và inject trước khi mở N4Activity. Nếu chưa inject, màn hình báo thiếu tích hợp; không giả phiên và không fallback demo.

`ActiveConversationTracker` không được tạo lại: N4 không sở hữu chat surface, receipt hoặc notification tin nhắn. N3/N5 tiếp tục quản lý tracker đó.

## N5: navigation, picker và realtime

Các route N4 đúng tên hợp đồng: Conversations, GroupDetails(conversationId), CreatePoll(conversationId), PollDetails(pollId), PickConversation(requestId), StartCall(conversationId, mode), Call(callId), CallHistory(conversationId nullable).

`CallEntry.start`/`open` chỉ mở route. Không tạo call/capture từ entry. Người dùng cấp quyền và xác nhận trong UI. Chat N5 gọi Navigator để mở nhóm/poll/call; N4 gọi Navigator Chat(conversationId) khi chọn hội thoại.

Để triển khai Navigator.pickConversation của host, delegate tới `n4Entry.pickConversation(requestId, callback)`. N4 trả conversationId hoặc null khi cancel/finish/logout; map callback được remove trước khi gọi để tránh lặp. Callback của N5 nên thuộc ViewModel/lifecycle phù hợp. Nếu process chết, callback trong RAM không tồn tại; N5 phải coi request đang dở là cancel khi khôi phục, không gửi forward tự động.

RealtimeClient chỉ có một connection Socket.IO do N5 sở hữu, WSS ở môi trường triển khai. N4 không tạo socket riêng. Lưu ý **subscribe trả logical room lease**: implementation N5 phải ref-count giữa chat/poll/group, tự restore các lease còn sống sau reconnect; close chỉ nhả lease của caller, không unsubscribe phòng mà chat vẫn cần. N4 không tăng lease khi reconnect. Đây là yêu cầu lifecycle Java cần thống nhất ở Mốc 0, không đổi command/payload Socket.IO trên wire.

N4 lắng nghe conversation.updated, membership.changed, poll.updated, presence.changed, session.revoked, call.invited/updated/signal; bỏ envelope sai, dedup eventId có giới hạn. Invalidation lấy lại DTO theo projection của actor; poll/call bỏ version cũ. Presence UNKNOWN không hiện online/lastSeen. Sau reconnect tải lại dữ liệu, không coi socket là lịch sử bền vững.

sendCallSignal nhận đúng union requestId/signalId/callId/negotiationId/type và SDP hoặc candidate. N5 relay/ACK; không broadcast SDP/ICE vào conversation room. N1/N2 vẫn phải xác thực participant và session thắng accept. ACK không được hiểu là media connected.

## API được sử dụng

Tất cả đường dẫn sau có prefix `/api/v1`, auth do shared transport xử lý:

| Phần | Method và path |
|---|---|
| Conversations | POST /conversations/direct; GET /conversations; GET /conversations/{id}; PATCH /conversations/{id}/preferences |
| Presence | GET /users/{userId}/activity; áp dụng privacy từ response/event |
| Groups | POST /groups; PATCH /groups/{id}; GET/POST /groups/{id}/members; PATCH/DELETE /groups/{id}/members/{userId}; PUT /groups/{id}/owner; POST /groups/{id}/leave |
| Polls | POST /conversations/{id}/polls; GET /polls/{id}; PUT /polls/{id}/vote; POST /polls/{id}/close |
| Calls | POST /calls; GET /calls; GET /calls/{id}; POST /calls/{id}/accept; POST /calls/{id}/reject; POST /calls/{id}/cancel; POST /calls/{id}/connected; POST /calls/{id}/end; GET /calls/{id}/ice-config |
| Qua host | PeopleSource dùng user-search repository N3; AttachmentGateway dùng upload/content chung |

Không có API xóa vật lý conversation, xóa phiếu, group call hoặc recording trong V1, nên không tạo endpoint thay thế.

## Tính đúng và an toàn

- Conversation giữ thứ tự và unreadCount của server, không sort/đếm lại ở client. Hidden list lọc hidden từ includeHidden=true nhưng vẫn tiếp tục cursor server.
- Search debounce 300ms, cancel request cũ; GET cùng path dùng single-flight, các callback cancel độc lập. Write không auto retry.
- Group tối đa 100 tính cả actor; role UI theo OWNER/ADMIN/MEMBER. Backend quyết định quyền cuối cùng.
- Tạo group/poll có key + payload giữ trong SavedStateHandle. Timeout không đổi key; retry nguyên nội dung. Chỉnh payload sau lần gửi chưa xác nhận báo IDEMPOTENCY_CONFLICT thay vì âm thầm tạo mới. Tạo call dùng cùng clientRequestId khi retry.
- Poll progress từ voteCount/totalVoters, version guard, không hồi sinh poll đã đóng. N4 chỉ đọc announcement POLL để đối chiếu ID; không viết MessageAdapter/Chat Screen.
- Call ACTIVE chỉ lấy từ Call API; local connected chỉ POST /connected. Thời lượng từ connectedAt/endedAt. Local deadline chỉ GET lại/đóng thông báo, không tự tạo trạng thái ENDED giả cho server.
- Caller/callee được chọn và canControl được kiểm tra trước capture/signaling. RINGING 45s và CONNECTING 30s do server cấp expiresAt; N4 kiểm tra lại trước accept. Các terminal reason do backend quyết định.
- Controller theo phiên, renderer theo screen; attach/detach có chủ sở hữu, giữ PeerConnection qua rotation, không giữ Activity trong controller. End/revoke/logout dừng capture, native resources và service.
- ICE config/credential lấy từ API; không có TURN credential/token hardcode và không log SDP/ICE/PII. Có giới hạn SDP 64 KiB, candidate 4 KiB, queue bounded và signal/negotiation dedup.
- Reconnect xác minh Call rồi lấy ICE config mới, cập nhật PeerConnection hiện có trước ICE restart. SDP callback có generation guard để callback cũ không áp vào negotiation mới.
- N4CallService chỉ start từ host visible sau user action. AUDIO chỉ yêu cầu micro; VIDEO thêm camera, không tự đổi mode khi thiếu camera. Không có overlay/full-screen-intent/boot capture.
- Native Material/OS transitions, ripple, BottomSheet, DiffUtil, poll progress và incoming fade 150ms; tôn trọng cài đặt tắt animator. Không có đo FPS hoặc profiler, nên chưa kết luận về độ mượt trên thiết bị.

## Dependency bổ sung

| Dependency | Phạm vi |
|---|---|
| androidx.lifecycle:lifecycle-livedata:2.10.0 | production, khai báo trực tiếp |
| androidx.lifecycle:lifecycle-viewmodel:2.10.0 | production, khai báo trực tiếp |
| androidx.swiperefreshlayout:swiperefreshlayout:1.2.0 | production |
| io.github.webrtc-sdk:android:150.7871.09 | production, org.webrtc + native library |
| org.json:json:20250517 | JVM test, không đóng gói vào production |

WebRTC artifact đã được đối chiếu [upstream](https://github.com/webrtc-sdk/android) và resolve qua Maven Central trong build. Quy tắc service tham chiếu [Android FGS restrictions](https://developer.android.com/develop/background-work/services/fgs/restrictions-bg-start).

## Kiểm thử và phần cần phối hợp

Kết quả lệnh thực tế, giới hạn môi trường và manual acceptance matrix ở `docs/n4/QA_REPORT.md`. Các phát hiện baseline ngoài phạm vi N4 ở `docs/n4/SECURITY_HANDOFF.md`.

Backend của N1/N2, implementation ports của N3/N5, HTTPS/WSS deployment, FCM dispatcher bootstrap và STUN/TURN chưa có trong repository này. Chưa có bằng chứng provider tuân thủ schema/transaction/idempotency/session projection. Cần chạy smoke integration và hai thiết bị thật/hai mạng khác nhau, ép relay TURN, thu hồi session/access, camera/micro permission, process death và background trước khi nghiệm thu cuộc gọi.
