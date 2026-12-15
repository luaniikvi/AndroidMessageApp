# Kiến trúc Android: một module, MVVM theo tính năng

Android chỉ còn Gradle module `:app`. Source nằm trong
`app/src/main/java/com/example/androidmessageapp/`:

```text
com.example.androidmessageapp/
├── App.java                # Application sở hữu dependency của tiến trình
├── di/                     # Bootstrap, graph, vòng đời session
├── navigation/             # Launcher và điều hướng giữa các tính năng
├── push/                   # Firebase Messaging Service và tích hợp FCM
├── core/
│   ├── contracts/          # Hợp đồng host, route, transport
│   ├── network/            # HTTP, encrypted session store, adapter
│   ├── realtime/           # Kết nối Socket.IO dùng chung
│   └── ui/                 # View/helper UI dùng chung
├── data/
│   ├── local/              # Room, DAO, entity, migration legacy
│   └── social/             # API, model và quy tắc social dùng chung
└── feature/
    ├── identity/           # ui/, data/, model/, host và route
    ├── conversations/      # ui/, data/, groups/, polls/
    ├── chat/               # ui/, data/, model/, platform/
    ├── calls/              # ui/, data/, model/, core/, media/, platform/
    └── device/             # ui/, data/, platform/, host và route
```

Các thư mục trên là package, không có Gradle build hoặc Manifest riêng.
Resource nằm trong `app/src/main/res`; component và permission trong
`app/src/main/AndroidManifest.xml`; schema Room trong `app/schemas`.

## Trách nhiệm

Luồng cơ bản: **View → ViewModel → Repository → data source**. View quan sát
LiveData và gửi thao tác qua method của ViewModel. Repository phối hợp dữ liệu;
data source thực hiện HTTP, socket, database hoặc file. Chỉ thêm domain/UseCase
khi nghiệp vụ phức tạp hoặc cần dùng lại, không tạo lớp chuyển tiếp cho mọi lời gọi.

Java, XML, ViewBinding và LiveData được giữ nguyên. Screen/adapter/ViewModel nằm
trong `ui`, repository trong `data`, model trong `model`. Bộ máy gọi điện,
recording và session giữ nguyên trách nhiệm. `di` nối các tính năng qua
constructor/host; feature không truy cập graph của feature khác.

Đợt refactor này hợp nhất module và package; không viết lại thuật toán đồng bộ,
transfer, signaling hoặc toàn bộ API trạng thái ViewModel. `ChatSnapshot` và các
state hiện có tiếp tục được dùng thay vì tạo UiState trùng lặp.

## Cấu hình và dữ liệu

- SDK và Java compatibility khai báo một lần trong `app/build.gradle.kts`.
- Dependency/plugin dùng `gradle/libs.versions.toml`, không còn `project(...)`.
- `applicationId` giữ nguyên `com.example.androidmessageapp`.
- Application là `App`, launcher là `navigation.ShellActivity`.
- `appApiBaseUrl` lấy từ Gradle property; mặc định HTTPS qua tunnel trong
  `gradle.properties`. Release vẫn kiểm tra endpoint theo cấu hình hiện có.
- FCM tùy chọn qua `appPushProvider=fcm` và các property `appFcm*`.
- Tên database, schema, preference, khóa Keystore, notification channel và
  namespace offline giữ nguyên để tiếp tục đọc dữ liệu đã lưu.
- Room legacy và offline chat store vẫn riêng biệt. Đổi cách lưu trữ phải có
  migration riêng; không dùng destructive migration khi chỉnh package.
- Logout, session generation, cancellation và account fencing giữ nguyên.

## Kiểm tra

Chạy từ root trên Windows:

```powershell
.\gradlew.bat :app:assembleDebug :app:assembleRelease :app:testDebugUnitTest :app:lintDebug :app:assembleDebugAndroidTest

# Social UI dùng debug fake, không gửi dữ liệu lên server
.\gradlew.bat :app:connectedDebugAndroidTest '-Pandroid.testInstrumentationRunnerArguments.package=com.example.androidmessageapp.social'

# Host lifecycle dùng Application fixture riêng
.\gradlew.bat :app:connectedDebugAndroidTest '-PchatHostRunner=com.example.androidmessageapp.feature.chat.ChatHostTestRunner' '-Pandroid.testInstrumentationRunnerArguments.class=com.example.androidmessageapp.feature.chat.DeviceChatHostAndroidTest'
```

Unit test nằm trong `src/test`; test cần debug fake nằm trong `src/testDebug`.
Instrumentation nằm trong `src/androidTest`. `src/chatHostTest` chỉ được thêm khi
có property `chatHostRunner`; không thay Application trong bộ test mặc định.
Demo/fake trong `src/debug` không đóng gói trong release.

Live backend test không chạy trong bộ mặc định; chỉ bật bằng harness tương ứng
trong `server/tests/android/`. Harness `main-live` xóa dữ liệu ứng dụng trên thiết
bị test nên chỉ dùng emulator dùng riêng. Hướng dẫn backend ở [README](../README.md),
vận hành ở [RUNBOOK](qa/RUNBOOK.md). Báo cáo có ngày là bằng chứng của snapshot
tương ứng, không phải cam kết về artifact mới.

## Xác minh sau refactor, 14/12/2026

- Build debug/release (R8), lint debug và APK instrumentation: thành công.
- JVM: 413 test, không lỗi. Lint: 39 cảnh báo, không lỗi.
- OPPO CPH2375: 66 test Social/chat/Room/startup/identity/privacy, tất cả qua.
- Chat host dùng Application fixture: 2 test, tất cả qua.
- Harness phía server: `npm --prefix server run typecheck` thành công.
- Qua UI điện thoại và tunnel: tạo tài khoản thử, đăng xuất/đăng nhập lại,
  tải hồ sơ, mở cài đặt/hội thoại, khôi phục phiên sau force-stop.
- Tài khoản thử còn trên backend, ứng dụng được để ở trạng thái đăng xuất.
- Chưa kiểm thử gửi tin/gọi giữa hai thiết bị hoặc FCM trong lượt này.

Log cục bộ: `app/build/reports/mvvm-refactor/`. Các file trong `build` không được
commit. APK release vẫn chưa ký theo cấu hình hiện có; thiết bị chạy bản debug.
