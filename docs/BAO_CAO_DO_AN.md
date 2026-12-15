> Historical snapshot before the single-module refactor. Current architecture: [ARCHITECTURE](ARCHITECTURE.md).

# Báo cáo đồ án — AndroidMessageApp

Tài liệu này thay cho báo cáo Word: cùng nội dung, cùng ảnh, dạng Markdown trong repo nên luôn khớp
với commit đang chạy. Ảnh chụp màn hình nằm ở `docs/qa/screens/` (thêm dần khi chạy từng chức năng).

## 1. Thông tin chung

| Mục | Giá trị |
| --- | --- |
| Tên ứng dụng | AndroidMessageApp |
| applicationId | `com.example.androidmessageapp` |
| Phiên bản | versionCode **2**, versionName **1.1** |
| minSdk / targetSdk / compileSdk | 30 / 37 / 37 |
| Backend | Node 24 + Fastify 5 + PostgreSQL 16, `https://luaniikvi.online/api/v1/` |
| Realtime | Socket.IO namespace `/v1`, Engine.IO qua tunnel |
| Gọi thoại/video | WebRTC + coturn TURN relay (xem mục 6) |
| Nhánh nghiệm thu | `integration` |
| Ngôn ngữ UI | Tiếng Việt |

## 2. Kiến trúc

### 2.1 Ứng dụng Android (MVVM, đa module)

```
app/                        Activity shell, Application, push, DI thủ công
android/foundation/         contracts, ui, n4 (WebRTC), network, realtime
android/feature/            identity, device, conversations, calls, chat
android/demo/               identity, conversations, chat (chỉ bản debug)
server/src/domain/          identity, conversations, messaging, calls, social
server/src/messaging/       cổng messaging dùng chung (repository + outbox)
server/src/push/            provider FCM + outbox bền vững
```

Luồng một lượt gửi tin: `ChatSurface` → `ChatViewModel` → `MessageRepository` (Room, outbox
`clientMessageId`) → `HttpApi` (`POST /messages`, idempotent) → server ghi cùng transaction với
`messaging.push_outbox` → worker FCM → Socket.IO `message.created` → peer hiển thị.

### 2.2 Ranh giới tin cậy

- UI không tự gọi mạng: mọi thao tác qua ViewModel/repository.
- `SessionStore` mã hóa token bằng Android Keystore; **không phải E2EE** — server đọc được nội dung.
- Push chỉ chứa metadata (`type`, `messageId`, `conversationId`); nội dung tin tải qua HTTP sau khi mở.

## 3. Chức năng đã có

| Nhóm | Chức năng |
| --- | --- |
| Tài khoản | đăng ký, đăng nhập, refresh xoay vòng, đăng xuất thu hồi token, đổi/đặt lại mật khẩu, privacy |
| Hồ sơ | tên, bio, avatar (upload/xóa), `activityVisible` |
| Bạn bè | tìm người dùng, lời mời vào/ra, chấp nhận/từ chối/hủy, bỏ bạn, chặn |
| Trò chuyện | direct/group, gửi text/ảnh/file/voice, trả lời, sửa, thu hồi, ghim, cảm xúc, chuyển tiếp |
| Nhóm | tạo, thêm/xóa thành viên, đổi vai trò, chuyển owner, rời nhóm, lưu trữ |
| Poll | tạo 2–10 lựa chọn, bình chọn, đóng |
| Realtime | typing, presence, receipt, message.created/recalled/reaction, conversation/membership |
| Cuộc gọi | audio/video 1-1, ICE config từ TURN, lịch sử cuộc gọi |
| Thiết bị | đăng ký push token theo installation, bật/tắt thông báo |
| Vận hành | health/ready, retention worker, push outbox, API matrix 69/69 |

## 4. Kết quả kiểm thử (bằng chứng thật)

| Gate | Kết quả | Ghi chú |
| --- | --- | --- |
| `:app:assembleDebug` + `testDebugUnitTest` | PASS | JDK 25, Gradle 9.6, AGP 9.5.3 |
| `:app:assembleRelease` (R8) | PASS | version 2/1.1, FCM bật, endpoint đúng domain |
| `ops/api-matrix.cjs` | **69/69 PASS** | 62 operation + 7 ca chéo quyền qua domain thật |
| `ops/limits-probe.cjs` | **5/5 PASS** | 413 JSON, 422, 429 |
| `ops/realtime-smoke.cjs` | PASS | 2 socket, subscribe, gửi HTTP → event peer |
| `ops/soak.cjs` 15 phút | PASS | RSS 39→46 MB, handle không tăng, 0 lỗi |
| `server/tests/push/provider-modules.unit.test.ts` | **7/7 PASS** | FCM JWT + Mailjet SMTP + không lộ secret |
| `ops/turn-check.mjs` + `ops/provider-check.mjs` | PASS | coturn allocate thật `lifetime=600s relayed=true` |
| `ops/env-audit.mjs` | PASS | secret ≥ 32 byte, không placeholder |

## 5. Cài đặt và chạy

Xem `docs/qa/RUNBOOK.md`. Tóm tắt:

```powershell
# Backend
docker start android-app-server-postgres
.\ops\start-server.ps1 -Background
# Ứng dụng
.\gradlew.bat :app:assembleRelease      # endpoint cố định luaniikvi.online
adb install -r app\build\outputs\apk\release\app-release-unsigned.apk
```

## 6. Hạ tầng provider

| Provider | Trạng thái | Bằng chứng |
| --- | --- | --- |
| FCM | client sẵn sàng (`FCM_ENABLED=true`), cần service-account JSON để backend gửi | BuildConfig release xác nhận; gửi thật cần `ops/fcm-service-account.json` |
| Email reset | adapter Mailjet SMTP hoàn chỉnh, dialogo tới AUTH | `ops/reset-delivery-probe.mjs` tới bước password; cần API key Mailjet |
| TURN | coturn Docker chạy, server cấp credential ký HMAC | `allocate ok lifetime=600s relayed=true` |

## 7. Giới hạn đã biết (không tuyên bố quá)

- **Không E2EE**: HTTPS + mã hóa at-rest; server thấy nội dung.
- Chưa nghiệm thu trên **hai điện thoại thật + hai mạng**; emulator không có Google Play services nên
  FCM thật không chạy được ở đây.
- Chưa có soak **24 giờ**, load **30 phút/10 user**, backup ngoài host, monitoring ngoài host.
- FCM/Mailjet cần credential còn thiếu (service account, API key) để gửi thật.
- Release hiện ký bằng **TEST** keystore, không dùng để phát hành Play.

## 8. Cấu trúc báo cáo và ảnh

Ảnh mỗi chức năng đặt trong `docs/qa/screens/<nhóm>.png`, chụp từ APK release trên emulator
(`docs/qa/ONLINE_DEPLOYMENT_2026-12-12.md` ghi cách chụp). Không đưa ảnh chứa token/mật khẩu.

## 9. Tài liệu liên quan

- `docs/PROJECT_COMPLETION_CHECKLIST.md` — 169 mục nghiệm thu, trạng thái từng mục.
- `docs/qa/RUNBOOK.md` — vận hành, sự cố, backup/restore.
- `docs/qa/ONLINE_DEPLOYMENT_2026-12-12.md` — bằng chứng triển khai online.
- `docs/qa/COMPLETION_PROGRESS.md` — nhật ký tiến độ và commit.
