# Kiến trúc và điểm khởi động

## Phạm vi

Mô tả cây tích hợp sau T01–T13 và cấu hình T14. Các kết quả bên dưới là local; candidate merge cuối và GitHub Actions cần xác minh riêng. Tài liệu lịch sử không thay thế hướng dẫn này.

## Ranh giới Android

`settings.gradle.kts` đăng ký các module sau:

| Module | Vị trí | Trách nhiệm |
| --- | --- | --- |
| `:app` | `app/` | APK chính, manifest/launcher, composition Application, Java/Room v2 và receiver Firebase. |
| `:app-shell` | `android/app/` | Thư viện shell, startup/session binding và điều phối route; không phải APK độc lập. |
| `:foundation:contracts` | `android/foundation/contracts/` | Hợp đồng host, session, route và cổng tích hợp feature. |
| `:foundation:ui`, `:foundation:social` | `android/foundation/` | UI và nền tảng dùng chung cho feature social. |
| `:foundation:network`, `:foundation:realtime` | `android/foundation/` | HTTP, session store/adapter và kết nối realtime. |
| `:feature:identity`, `:feature:device` | `android/feature/` | Identity/profile/people, đăng ký thiết bị và cài đặt thông báo. |
| `:feature:conversations`, `:feature:calls`, `:feature:chat` | `android/feature/` | Conversation/group/poll, call và chat qua các cổng dùng chung. |
| `:demo:identity`, `:demo:conversations`, `:demo:chat` | `android/demo/` | APK demo riêng; chạy demo không nghiệm thu APK chính. |

`:demo:chat` hiện là shell preview với manifest stub, chưa phải demo chat độc lập. Build file được khai báo rõ trong Git; không sinh module fallback khi thiếu source. Nghiệm thu chat chạy trên `:app`.

### Android Application và route

Manifest `app/src/main/AndroidManifest.xml` đăng ký `com.example.androidmessageapp.shell.ProductionApplication`; launcher là `ShellActivity`. Đăng nhập local đã bỏ; màn demo cũ chỉ còn trong debug, không export. Room v2 giữ profile và quan hệ, bỏ credential qua migration, không reset DB. Backup/cloud/device transfer chỉ cho phép file appearance dự phòng; session, device, ledger và DB không được backup.

`ProductionApplication` sở hữu `SessionStore`, `HttpApi`, executors, `DeviceCoordinator` và chat surface factory. `ProductionBootstrap` restore session trên storage executor, rồi bind/dispose shell trên main thread. Trạng thái startup gồm `RESTORING`, `ANONYMOUS`, `READY`, `FAILED`, `CLOSED`. Endpoint thiếu/sai đi vào lỗi cấu hình có thể thấy được.

Endpoint lấy từ Gradle property `appApiBaseUrl` vào `BuildConfig.API_BASE_URL`; mặc định trong `gradle.properties` là `https://luaniikvi.online/api/v1/`. `HttpApi` yêu cầu HTTPS và đường dẫn kết thúc bằng `/api/v1/`. Có thể ghi đè endpoint khi build từ root:

```powershell
.\gradlew.bat :app:assembleDebug -PappApiBaseUrl=https://luaniikvi.online/api/v1/
```

Thay host ví dụ bằng endpoint HTTPS thực tế có chứng chỉ được thiết bị tin cậy. Backend HTTP cần TLS reverse proxy. Với emulator và PostgreSQL dùng riêng, `npm run test:android:main` tạo proxy/certificate tạm và chạy APK chính; xem [CHECKS.md](../server/CHECKS.md). Production giữ TLS và hostname verification.

Application đăng ký entry `Auth`, `Profile`, `People`, `Settings`, `Chat`; shell điều phối các route feature còn lại qua registry. `ProductionSession` gắn HTTP/people/avatar/chat vào một identity epoch, đóng tài nguyên khi thay session. Chat surface dùng cùng session graph; navigation tới group/poll/call và callback picker được chặn theo session/lifecycle.

HTTP, realtime và chat dùng cùng `SessionStore`/identity epoch. Adapter HTTP lấy bearer/refresh qua session hiện tại; logout hoặc thay tài khoản vô hiệu callback cũ và đóng surface/socket cũ. Activity và bubble dùng chung chat host/session, kiểm tra lifecycle trước navigation. Socket.IO kiểm tra session và quyền hiện hành trên các socket ứng viên, không cache quyền xuyên request.

`ProductionMessagingService` nhận data message/token refresh, đăng ký qua `DeviceCoordinator`. Receiver chờ restore, dedup event, kiểm tra quyền/mute/foreground; cuộc gọi qua `VerifiedIncomingCalls`. Xem [PUSH.md](../server/PUSH.md) cho disabled/fcm, rotation và giới hạn logout offline.

## Backend và hợp đồng

| Vị trí | Trách nhiệm / entrypoint |
| --- | --- |
| `server/src/bootstrap/main.ts` | Production tích hợp N1 + N2; `npm run dev`, `npm start` và Docker mặc định chọn entrypoint này. |
| `server/src/bootstrap/runtime.ts`, `integrated.ts` | Composition, provider injection, DB readiness, call sweep, shutdown và adapter N1–N2. |
| `server/src/bootstrap/n1.ts` | Domain-only qua `dev:n1` / `start:n1`; không phải backend messaging đầy đủ. |
| `server/src/foundation/` và các thư mục domain | Cấu hình, HTTP/auth/access, identity/device/conversation/group/poll/call. |
| `server/src/messaging/` | Package N2 độc lập, HTTP messaging/Socket.IO và persistence; cài lockfile riêng. |
| `server/src/push/` | Payload/delivery sẵn có và bộ nạp FCM provider qua `IntegratedOptions.sendPush`. |
| `contracts/` | Schema, OpenAPI, examples/fixtures để kiểm tra các ranh giới. |
| `scripts/db/`, `server/migrations/` | Công cụ migration/ownership và migration SQL theo checksum. |

Production phục vụ REST dưới `/api/v1`, Socket.IO namespace `/v1`, cùng `/health` và `/ready`. Áp dụng migration trước startup; backend cùng vòng đời đóng messaging và DB khi nhận SIGINT/SIGTERM. Không sửa migration đã áp dụng.

Xem [README](../README.md) để chạy local, [RUNTIME.md](../server/RUNTIME.md) để build/stage/Docker, [CHECKS.md](../server/CHECKS.md) để cài cả hai package và chạy offline/PostgreSQL, [PUSH.md](../server/PUSH.md) để cấu hình provider và payload Android. Credentials chỉ đến từ runtime/provider; tài liệu không chứa giá trị thật.

## Xác minh local và giới hạn

T09 đã chạy bốn pha APK chính với Application thật: login/list/chat gửi-nhận, gián đoạn polling/catch-up, profile/People/settings/logout/relogin; lưu session; force-stop/restore identity; lỗi transport rồi retry. T07 kiểm tra migration giữ dữ liệu, manifest và backup allowlist trên emulator. T08 dùng provider stub và kiểm tra receiver/call; FCM thật chưa chạy vì thiếu credentials và thiết bị đăng ký.

T13 chạy offline gate, PostgreSQL migration/integration, packaged runtime và HTTP/Socket.IO tích hợp (46/46 N1 routes). T11 chạy root/standalone build, unit/lint và clean checkout; clean chỉ xóa output checkout của nó. Demo identity không có unit source, không tính là test đã chạy.

T12 giảm tổng query N=2 từ 32 xuống 27, N=100 từ 914 xuống 713; summary còn 2 query/page, vẫn có việc O(N) cho membership/projection. T13 với 104 sockets giảm session/auth checks của subscriber event từ 104/104 còn 2/2, user event còn 3/3 kèm một membership query, targeted call còn 2/2. Presence giữ nguyên; socket không liên quan có thể chờ heartbeat/revoke/expiry để dọn.

Các kết quả trên không xác nhận GitHub Actions/branch protection, live FCM, email/TURN hay WebSocket upgrade qua proxy HTTPS test. Candidate sau merge phải chạy gate cuối trước push main. Lệnh tái lập nằm trong README, CHECKS và RUNTIME; không cần commit generated output. Thiếu implementation module bắt buộc làm cấu hình root thất bại rõ. Dependency trùng dùng version catalog, giữ nguyên version.
