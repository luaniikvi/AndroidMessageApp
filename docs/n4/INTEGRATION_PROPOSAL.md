# Thay đổi tích hợp cần xác nhận trước khi áp dụng

Các thay đổi dưới đây chạm vùng chung do N3/N5 phối hợp sở hữu. Người dùng đã xác nhận: “Duyệt các thay đổi tối thiểu theo đề xuất”. Các thay đổi cần thiết đã được áp dụng trong phiên triển khai; Final QA không thay thêm hai file cấu hình này. Nội dung đề xuất gốc được giữ để truy vết quyết định.

## 1. Gradle app (N3)

Thêm dependency cần thiết, giữ nguyên SDK/AGP/Gradle/Java/theme hiện tại:

```kotlin
implementation("androidx.lifecycle:lifecycle-livedata:2.10.0")
implementation("androidx.lifecycle:lifecycle-viewmodel:2.10.0")
implementation("androidx.swiperefreshlayout:swiperefreshlayout:1.2.0")
implementation("io.github.webrtc-sdk:android:150.7871.09")
```

Lifecycle đang có transitively trong cache; khai báo trực tiếp làm rõ dependency N4. Phiên bản WebRTC được xác minh từ README upstream và Maven Central, không dùng `org.webrtc:google-webrtc` đã ngừng xuất bản. Test JSON có thể cần `testImplementation("org.json:json:20251224")` nếu Gradle test cần giải mã fixture trên JVM; sẽ xác minh artifact trước khi thêm.

## 2. Shared contracts mới (N3 foundation, N5 realtime, N4 call ports)

Đề xuất tạo `com.example.androidmessageapp.foundation.contracts` do baseline hiện chưa có. Chỉ interface/POJO, không networking/auth/socket implementation:

- SessionProvider: observeSession(), getAccessToken(), refreshOnce(callback), logout(). SessionState có userId/sessionId/authenticated.
- HttpTransport: execute(HttpRequest, SessionPolicy, callback) trả Cancellation; HttpResponse có statusCode/body, TransportError có code; callback bất đồng bộ. Auth/refresh do N3 quản lý.
- RealtimeClient: connectionState(), addEventListener(), subscribe(), unsubscribe(), typing(), sendCallSignal(); trả Subscription/Cancellation để cleanup.
- Navigator: open(Route), pickConversation(requestId, callback). Kết quả picker có conversationId nullable để biểu diễn cancel.
- Route: Conversations, GroupDetails, CreatePoll, PollDetails, PickConversation, StartCall, Call, CallHistory; Chat chỉ khai báo đích N5, không tạo chat UI.
- CallEntry, IncomingCallHandler do N4 sở hữu đúng mục 9.4 hợp đồng.
- AttachmentGateway nhận URI + GROUP_AVATAR + conversationId để N4 dùng upload chung; phần upload transport thuộc N2/N3/N5.
- RouteRegistry đăng ký feature factory đúng một lần; implementation registry/host tối thiểu chỉ phục vụ route N4, không thay hệ thống điều hướng nếu nhóm cung cấp sau đó.

Chữ ký Java cuối cùng sẽ được ghi trong source và consumer tests; không thay wire DTO, API, event hoặc business rule đã có. Nếu nhóm có baseline shared ports ở nhánh khác, cần dùng baseline đó thay vì tạo bản cạnh tranh.

## 3. Manifest (N3 phối hợp N4)

- Thêm INTERNET, RECORD_AUDIO, CAMERA, MODIFY_AUDIO_SETTINGS, FOREGROUND_SERVICE, FOREGROUND_SERVICE_MICROPHONE, FOREGROUND_SERVICE_CAMERA, POST_NOTIFICATIONS.
- Camera và microphone uses-feature required=false để thiết bị không có camera vẫn cài được và gọi AUDIO.
- N4 host Activity và call Activity: exported=false; không đổi launcher LoginActivity.
- Call service: exported=false, foregroundServiceType="microphone|camera"; khởi động từ Activity visible sau user action + runtime grants. Không capture từ push.
- Incoming notification dùng channel riêng, PendingIntent immutable, key callId, GET xác minh trước hiển thị. Không tự xin full-screen intent/overlay/exact alarm.
- Demo launcher chỉ khai báo trong `app/src/debug/AndroidManifest.xml`, tách khỏi release.

## 4. Bootstrap/injection (N3 phối hợp N4)

- Thêm N4 feature factory nhận SessionProvider/HttpTransport/RealtimeClient/Navigator/AttachmentGateway, không tạo implementation N3/N5.
- Demo Activity tạo fake graph riêng khi build debuggable; không đổi MainActivity/LoginActivity hoặc nối demo vào account thật.
- Integration host phải gọi install một lần sau login, close khi logout. Khi chưa inject, báo thiếu integration; không fallback fake âm thầm.

## Nguồn kỹ thuật đã kiểm tra

- https://github.com/webrtc-sdk/android (artifact WebRTC hiện có).
- https://developer.android.com/develop/background-work/services/fgs/restrictions-bg-start (hạn chế background/while-in-use).
- https://developer.android.com/develop/background-work/services/fgs/service-types (camera/microphone service type).

Xác nhận đề xuất này cho phép bổ sung các file/config tối thiểu trên; không cho phép sửa login, token, Room schema, friend, chat hoặc backend.
