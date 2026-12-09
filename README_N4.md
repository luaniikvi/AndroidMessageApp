# N4 — Hội thoại, nhóm, bình chọn, cuộc gọi và app shell

Các module Android cho hội thoại, nhóm, bình chọn, cuộc gọi và app shell. Tài liệu này mô tả cấu trúc module, cách build/demo và các port cần tích hợp với phần tài khoản, chat và backend.

## Phạm vi thay đổi

N4 sở hữu build/Gradle, app shell, điều hướng, theme chung tối thiểu, Java contracts, hội thoại/nhóm/bình chọn/calls, demo conversations và CI Android. Mã N3/N5 hiện có ở `app/src/main/java/.../{view,data,models,common}` được giữ nguyên; không di chuyển hoặc sửa tài khoản, bạn bè, chat, Room. Backend không được sửa.

Các báo cáo QA có sẵn trong `docs/n4/` ghi lại bản trước tách module. Kết quả đó không thay thế kiểm thử runtime của bản module hiện tại.

## Module và build

| Module | Nội dung |
|---|---|
| `:app` | App hiện có; launcher app shell N4; các lớp legacy giữ nguyên |
| `:app-shell` → `android/app` | Composition, bootstrap theo phiên, registry/navigation, route host và placeholder |
| `:foundation:contracts` | Interface/POJO chung; không có auth/socket implementation |
| `:foundation:n4` | DTO, decoder, HTTP/event helpers và ViewModel base dùng nội bộ N4 |
| `:foundation:ui` | Theme DayNight, tài nguyên `n4_`, binding và UI helper |
| `:feature:conversations` | Hội thoại, nhóm, thành viên, bình chọn |
| `:feature:calls` | Call UI/controller, WebRTC, notification/service và lịch sử |
| `:demo:conversations` | Demo N4 độc lập, fake HTTP/realtime/media; application ID `com.example.androidmessageapp.demo.conversations` |

Java N4 production và tài nguyên đã được chuyển vào các thư mục module tương ứng dưới `android/`; package Java giữ nguyên. Các feature nhận host/port; calls không import implementation conversations hoặc app shell. `ConversationLookup` là port đọc tên hội thoại cho lịch sử gọi.

Các module `foundation/network`, `foundation/realtime`, `feature/identity`, `feature/device`, `feature/chat`, `demo/identity`, `demo/chat` được đăng ký sẵn. Khi chưa có build file của chủ sở hữu, cấu hình baseline tại root chỉ cung cấp module rỗng hoặc launcher placeholder N4. Không có implementation N3/N5 mới. Khi chủ sở hữu thêm build file, fallback tự ngừng áp dụng. Demo identity/chat build được ở mức placeholder, chưa phải nghiệm thu tính năng của họ.

Giữ AGP 9.5.2, Gradle 9.6.0, compile/target SDK 37, minSdk 30, Java source/target 11 và Gradle daemon toolchain 25. Build tools được pin ở 36.0.0, đúng SDK hiện có.

```powershell
.\docs\n4\verify.ps1
```

Lệnh trên build app Debug/Release, ba demo, APK kiểm thử N4, rồi chạy lint và unit test mọi module. Release app vẫn unsigned. CI tương ứng nằm trong `.github/workflows/android.yml`.

## Chạy demo N4

Cài `android/demo/conversations/build/outputs/apk/debug/conversations-debug.apk` rồi mở **N4 Demo**. Có thể cài song song với app chính vì application ID khác.

Demo dùng cùng repository/DTO/UI production nhưng HTTP, realtime và media giả. Có nhãn media mô phỏng. Fixture chỉ cập nhật trong bộ nhớ; không truy cập tài khoản hoặc Room thật. Fake WebRTC không chứng minh audio/video, signaling hoặc TURN đã chạy.

APK instrumentation nằm ở `android/demo/conversations/build/outputs/apk/androidTest/debug/`. Khi đã có thiết bị authorized và cài cả hai APK, có thể chạy helper Xiaomi:

```powershell
python docs/n4/run-device-tests.py --adb D:\Android\Sdk\platform-tools\adb.exe
```

Helper mặc định chạy package demo độc lập và toàn bộ test N4. Không cài/gỡ ứng dụng, không clear data hoặc đổi permission. `verify.ps1 -WithDevice` dùng Gradle connected tests cho demo độc lập.

## Tích hợp app shell

App shell là trách nhiệm N4. N3/N5 bàn giao implementation port và entry factory của phần mình. Application composition gọi trên main thread khi có dependency thật:

```java
Map<Route.Name, RouteRegistry.Entry> entries = new EnumMap<>(Route.Name.class);
// Chủ feature cung cấp Auth/Profile/People/Settings/Chat entry theo interface.
ShellBootstrap shell = ShellBootstrap.install(applicationContext,
    new ShellBootstrap.Dependencies(sessionProvider, httpTransport,
        realtimeClient, attachmentGateway, peopleSource, entries));
```

Shell theo dõi session restore/login/logout, tạo graph N4 khi userId/sessionId hợp lệ, đăng ký entry N4 đúng một lần và dọn graph cũ khi đổi phiên/thu hồi. `shell.incoming(payload)` nhận payload calls từ dispatcher N3; `shell.logout()` đóng N4 trước khi gọi session logout. Chủ implementation vẫn chịu trách nhiệm thu hồi token/phiên và disconnect transport.

Thiếu dependency hoặc entry thì app hiển thị màn hình chờ tích hợp. Không tự tạo fake session hoặc thay WebRTC thật bằng fake. Retry chỉ mở lại lần khởi tạo bị lỗi; phiên đã logout hoặc revoked không được mở lại bằng retry. App shell không gọi trực tiếp Activity legacy hoặc implementation N3.

Toàn bộ route đã khai báo gồm Auth, Profile, People, Settings, Conversations, GroupDetails, CreatePoll, PollDetails, PickConversation, Chat, StartCall, Call, CallHistory. Picker trả ID hoặc cancel đúng một lần. Điều hướng đang đợi từ phiên cũ bị hủy.

Adapter typed `V1Event`/`TransportError` là phần bổ sung tương thích: chữ ký JSON/error cũ của RealtimeClient/HttpTransport vẫn hoạt động. `ChatSurfaceFactory` và `ActiveConversationTracker` chỉ là contract; implementation vẫn thuộc chủ feature tương ứng.

## Quyền sở hữu và phần cần phối hợp

```powershell
python docs/n4/check-scope.py
```

Kiểm tra chặn thay đổi ngoài phần N4 và import implementation chéo giữa conversations/calls.

API, provider tests, signaling, FCM và STUN/TURN cần backend N1/N2 cung cấp. Implementation session/HTTP/realtime và entry tài khoản/chat cần N3/N5 bàn giao. CI hiện kiểm tra Android; nghiệm thu tích hợp với backend vẫn cần chạy riêng.

Phải kiểm tra media thật trên hai thiết bị/hai mạng, ép TURN relay, quyền camera/micro, background/process death, session/access revocation và provider integration trước khi nghiệm thu gọi thoại/video. Kết quả runtime cũ không được dùng thay kiểm thử sau đợt tách module này.
