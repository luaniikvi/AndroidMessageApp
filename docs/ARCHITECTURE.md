# Kiến trúc và điểm khởi động

## Mốc mã nguồn

Backend/CI: `ab97382` sau `0e9c1cf`, trên base `40076fd91151dfbf89b890c20fc63d5b018cf974`. Module Android và startup được đọc từ base; Application, manifest, endpoint, session graph và chat navigation được đọc bằng `git show` tại commit primary `4197077`. Không dùng source chưa commit của worktree khác.

Đây là mô tả mã đã đọc, chưa chứng nhận tích hợp toàn ứng dụng. Primary phải cập nhật mốc này sau T06 và sau khi nhận nhánh `refactor/parallel-remaining-tasks`.

## Ranh giới Android

`settings.gradle.kts` đăng ký các module sau:

| Module | Vị trí | Trách nhiệm |
| --- | --- | --- |
| `:app` | `app/` | APK chính, manifest/launcher, composition Application; còn chứa Java/Room và Activity legacy. |
| `:app-shell` | `android/app/` | Thư viện shell, startup/session binding và điều phối route; không phải APK độc lập. |
| `:foundation:contracts` | `android/foundation/contracts/` | Hợp đồng host, session, route và cổng tích hợp feature. |
| `:foundation:ui`, `:foundation:n4` | `android/foundation/` | UI và nền tảng dùng chung cho feature N4. |
| `:foundation:network`, `:foundation:realtime` | `android/foundation/` | HTTP, session store/adapter và kết nối realtime. |
| `:feature:identity`, `:feature:device` | `android/feature/` | Identity/profile/people, đăng ký thiết bị và cài đặt thông báo. |
| `:feature:conversations`, `:feature:calls`, `:feature:chat` | `android/feature/` | Conversation/group/poll, call và chat qua các cổng dùng chung. |
| `:demo:identity`, `:demo:conversations`, `:demo:chat` | `android/demo/` | APK demo riêng; chạy demo không nghiệm thu APK chính. |

### Android Application và route

Tại `4197077`, manifest `app/src/main/AndroidManifest.xml` đăng ký `com.example.androidmessageapp.shell.ProductionApplication`; launcher là `ShellActivity`. Các Activity legacy vẫn được khai báo, nhưng không mang intent-filter launcher.

`ProductionApplication` sở hữu `SessionStore`, `HttpApi`, executors, `DeviceCoordinator` và chat surface factory. `ProductionBootstrap` restore session trên storage executor, rồi bind/dispose shell trên main thread. Trạng thái startup gồm `RESTORING`, `ANONYMOUS`, `READY`, `FAILED`, `CLOSED`. Endpoint thiếu/sai đi vào lỗi cấu hình có thể thấy được.

Endpoint lấy từ Gradle property `appApiBaseUrl` vào `BuildConfig.API_BASE_URL`; `HttpApi` yêu cầu HTTPS và đường dẫn kết thúc bằng `/api/v1/`. Sau khi tích hợp commit này, cấu hình build từ root có dạng:

```powershell
.\gradlew.bat :app:assembleDebug -PappApiBaseUrl=https://your-test-host.example/api/v1/
```

Thay host ví dụ bằng endpoint HTTPS thực tế có chứng chỉ được thiết bị tin cậy. Lệnh được đối chiếu với source tại `4197077`, chưa chạy trong lane backend/docs. Harness kiểm tra adapter HTTPS riêng được mô tả ở [CHECKS.md](../server/CHECKS.md), không chứng minh navigation APK chính.

Application đăng ký entry `Auth`, `Profile`, `People`, `Settings`, `Chat`; shell điều phối các route feature còn lại qua registry. `ProductionSession` gắn HTTP/people/avatar/chat vào một identity epoch, đóng tài nguyên khi thay session. Chat surface dùng cùng session graph; navigation tới group/poll/call và callback picker được chặn theo session/lifecycle.

Primary báo test manifest Application thiếu config và anonymous/recreation đã qua tại `4197077`; lane này chỉ đọc source, không chạy lại Android. Primary còn phải kiểm tra hành trình authenticated trên APK chính, restore/logout/account switch, route mandatory, receiver/token refresh và cập nhật tài liệu theo commit cuối. Không suy ra các phần đó đã hoàn tất từ demo hoặc test adapter.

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

## Điều kiện bàn giao

Primary nhận lần lượt `0e9c1cf` (provider), `ab97382` (CI) rồi commit tài liệu của lane này tại boundary đã commit. Chạy lại backend gate với test DB riêng và quan sát PR/merge queue thật. Nhận và test các handoff T10/T11/T12/T13/standalone đã đẩy trước đó; không làm lại chúng trong lane này.

Sau T06 và merge hai lane, primary cập nhật Application/route/endpoint theo SHA cuối, kiểm tra clean checkout Gradle/config và toàn app, rồi mới đánh dấu T14 VERIFIED. Mock FCM, local CI checks và tài liệu không thay cho nghiệm thu đó.
