# Tiến độ hoàn thiện — ledger bằng chứng

Cập nhật: **12/12/2026**, Asia/Bangkok. Snapshot mã nguồn: `0879328` cộng thay đổi local hiện có. Đây là ledger minh bạch cho [checklist](../PROJECT_COMPLETION_CHECKLIST.md), **không** thay đổi checkbox gốc và **không** phải hồ sơ nghiệm thu release.

## Phạm vi wave này

- Đã xử lý tài liệu QA-07/QA-08 trong các path được sở hữu: đánh dấu snapshot lịch sử/demo, sửa mô tả N2 còn nói Room chưa ghép và token `alice`/`bob`, thay link `README_N4.md` bằng tài liệu hiện có, cập nhật ghi chú heartbeat cũ ở tài liệu N1.
- Không khôi phục `README_N4.md`. Không sửa root README/ARCHITECTURE/checklist/contracts. Không chạy Gradle, không test DB/provider thật, không commit/push.
- Các kết quả local trong tài liệu cũ chỉ là **bằng chứng sẵn có**, không tự động trở thành acceptance hiện tại.

## Tổng hợp 169 mục checklist

| Nhóm | Số mục | Trạng thái trong wave | Bằng chứng local sẵn có | Còn thiếu để đóng |
|---|---:|---|---|---|
| `NET-01..11` | 11 | Chưa nghiệm thu | Checklist ghi public DNS/TLS/health/ready và APK debug endpoint đã kiểm ở mức local/domain | Thiết bị thật Wi-Fi + 4G/5G, hành trình APK qua domain, proxy/rate-limit/body-limit/recovery |
| `SRV-01..12` | 12 | Chưa nghiệm thu | Checklist ghi local `check:offline`/`check:postgres`, migration và HTTP/Socket.IO local | Env triển khai, backup/restore ngoài host, retention, đo tải, Docker/replica thực tế |
| `ID-01..09` | 9 | Chưa nghiệm thu | Test domain/session local | Hai tài khoản thật trên APK, refresh/revoke, nâng cấp Room, backup/device-transfer, máy dùng chung |
| `MAIL-01..05` | 5 | Pending credential | Adapter và test fake payload | SMTP/API credential thật, DNS/sender, hộp thư thật, token expiry/one-use end-to-end |
| `PUSH-01..10` | 10 | Pending credential/device | Provider loader + stub HTTP/local receiver test | Firebase project/credential thật, FCM foreground/background/cold start, token rotate, lỗi/quota/retry |
| `RT-01..07` | 7 | Chưa nghiệm thu | Domain polling/WebSocket handshake và Socket.IO tests local | APK upgrade WebSocket, namespace auth, reconnect/catch-up, proxy idle, restart presence |
| `CHAT-01..19` | 19 | Một phần source/test, chưa acceptance | Test chat/action local và N4 device test | Durable outbox/process death, voice end-to-end, photo preview, pins UI, picker allowlist, offline cache |
| `SOC-01..07` | 7 | Một phần local | N4 unit/instrumented tests với fixture | Ba account/role trên backend thật, đồng thời add/remove/vote/close, quyền sau revoke |
| `CALL-01..11` | 11 | Pending TURN/device | WebRTC build và N4 UI/lifecycle test local | Deploy coturn, credential thật, hai thiết bị/hai mạng, relay-only, audio route, đo tài nguyên |
| `SEC-01..09` | 9 | Chưa nghiệm thu | Review source/lint local | Audit secret/history/artifact, IDOR live, log thật, release manifest, dependency scan |
| `UI-01..08` | 8 | Một phần local | N4 device UI test, lint local | APK chính trên thiết bị nhỏ/landscape/font200%/RTL/TalkBack, profiler, R8 runtime |
| `QA-01..09` | 9 | QA-07/08 đã xử lý tài liệu; còn lại pending | Báo cáo QA/N4 local | Instrumentation APK chính, hai thiết bị, CI remote, clean checkout, generator/contracts nếu đổi schema |
| `REL-01..06` | 6 | Pending signing/report | Release unsigned build local | Keystore ký ngoài Git, cài máy sạch, nâng cấp giữ dữ liệu, Word report/LMS/demo |
| `RLY-01..28` | 28 | Chưa nghiệm thu | Một phần unit/integration local | 20 chu kỳ mạng, 10 force-stop, 10 backend restart, JWT expiry, soak/device evidence |
| `OPS-01..08` | 8 | Chưa nghiệm thu | Runbook/harness có một phần trong repo | Service cold boot, monitor/cảnh báo, backup ngoài host + restore đo RPO/RTO, drill staging, APK ký |
| `DONE-01..10` | 10 | **Chưa đóng mục nào** | Không có acceptance release | Toàn bộ cổng cuối, gồm 1.000 lượt gửi, latency/load, 24 giờ soak và provider thật |

## Cổng còn pending (không được giả đánh dấu)

- Thiết bị: hai điện thoại thật, hai mạng độc lập, APK/release hiện hành; thêm lượt hai installation cùng account.
- FCM: credential/project thật, token thiết bị thật, foreground/background/cold start, lỗi/quota và Doze.
- Email: provider thật, credential ngoài repo, gửi/nhận hộp thư thật và toàn chu trình reset.
- TURN: coturn có public IP, secret/URL thật, UDP/TCP relay và bằng chứng relay-only hai mạng.
- Ký release: keystore ngoài Git, cấu hình signing, verify signature và cài trên máy sạch.
- Backup ngoài host: lịch sử backup, restore diễn tập, RPO ≤24 giờ và RTO ≤60 phút có số đo.
- Soak: server/worker 24 giờ, hai máy dùng thật ≥2 giờ, 100 vòng chat và các cuộc gọi theo checklist.
- CI remote/branch protection, clean checkout xác nhận và hồ sơ đồ án/LMS.

Không tạo `RELEASE_ACCEPTANCE.md` trong wave này vì chưa có kết quả acceptance thật.

## Thay đổi tài liệu trong wave

- `docs/n2/README.md`, `docs/n2/ANDROID_TEST.md`, `docs/n2/CHAT_ACTIONS.md`: banner lịch sử/demo; token `alice`/`bob`/`outsider` chỉ là fixture cổng 3102, không dùng cho APK chính.
- `docs/n1/README.md`, `docs/n1/ARCHITECTURE.md`, `docs/n1/INTEGRATION_REQUESTS.md`: sửa/đánh dấu snapshot heartbeat cũ; dẫn tới runtime gateway và tài liệu hiện hành.
- `docs/n4/FINAL_QA_REVIEW.md`: thay link `README_N4.md` bằng README/ARCHITECTURE/PUSH/CHECKS/RUNTIME hiện có.
- `docs/n4/DEVICE_QA_REPORT.md`: ảnh build output đổi thành đường dẫn code, tránh link hỏng sau `clean`.
- `docs/n4/FILE_INVENTORY.md`, `docs/n4/FILE_REVIEW_LEDGER.md`, `docs/n4/IMPLEMENTATION_PLAN.md`, `docs/n4/check-scope.py`: ghi chú/xóa kỳ vọng khôi phục `README_N4.md`.

## Giới hạn đã biết

- `android/foundation/ui/src/main/res/values/n4_strings.xml` vẫn chứa chuỗi trỏ `README_N4.md`; file nguồn này ngoài phạm vi docs được sở hữu nên không sửa trong wave.
- `contracts/domain/api-status.json` vẫn còn mô tả conditional heartbeat cũ; contracts ngoài phạm vi sở hữu nên không sửa. Runtime hiện hành dùng `signalingActivity` trong `server/src/realtime/gateway.mjs`.
- Các báo cáo N1/N4 vẫn là snapshot ngày 08/12/2026; không đại diện release hiện tại.

## Kiểm tra tài liệu đã chạy

- Quét link tương đối trong `docs/n1`, `docs/n2`, `docs/n4`: không còn link Markdown hỏng tới `README_N4.md` hoặc ảnh build output.
- `rg "README_N4"` trong docs sở hữu chỉ còn đề cập lịch sử/code span, không còn hyperlink tới file đã xóa.
- File sửa giữ UTF-8 không BOM. Không chạy Gradle theo yêu cầu orchestrator.