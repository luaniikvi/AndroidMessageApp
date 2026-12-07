# QA N4 — 08/12/2026

## Kết quả mới nhất — điện thoại thật

Đã chạy và sửa lỗi trực tiếp trên điện thoại Android14/API34 của người dùng. **16/16 test Android N4 PASS**, gồm3 lifecycle,6 race/access,7 UI journeys. Debug/Release unsigned/test APK build PASS; 38 test JVM PASS; Lint0 error/29 warning/3 note. Đã cài bản Debug sửa lỗi, giữ dữ liệu ứng dụng chính và mở lại N4 Demo. Báo cáo, các lỗi đã sửa, SHA-256 APK và screenshot tại [DEVICE_QA_REPORT.md](DEVICE_QA_REPORT.md).

Phần gọi hai thiết bị, media thật và backend integration vẫn chưa nghiệm thu, được hoãn theo yêu cầu. Các mục về emulator/ADB unauthorized dưới đây lưu lịch sử của lượt trước, không còn là trạng thái kết nối điện thoại hiện tại.

## Lượt Final QA trước khi kết nối điện thoại

`docs/n4/verify.ps1` chạy lại sau sửa source và test: BUILD SUCCESSFUL, exit0. Debug, Release unsigned, Android test APK PASS. JVM **38 PASS**, failure0/error0: ApiConsumerContractTest14, ModelConsumerContractTest16, InputAndIdentityTest7, baseline1. Lint **0 error, 29 warning, 3 hint**; trước QA52 warning. Không suppression, không nâng dependency hoặc chỉnh code ngoài quyền N4. Log: `app/build/n4-final-qa/verify-final.log`.

Đã review 114 file mới + 2 file tracked sửa. Hai file tracked Gradle/manifest giữ nguyên SHA so với đầu QA; mục đích, lỗi đã sửa, các phần thiếu integration và handoff tại [FINAL_QA_REVIEW.md](FINAL_QA_REVIEW.md). Từng file: [FILE_REVIEW_LEDGER.md](FILE_REVIEW_LEDGER.md). Từng warning: [LINT_FINAL_REVIEW.md](LINT_FINAL_REVIEW.md).

N4 instrumentation hiện có **9 bài đã biên dịch** (3 lifecycle/UI và 6 controller/access/room race), **chưa chạy vì ADB unauthorized**; không tính bài chỉ compile vào PASS runtime.

APK Debug SHA-256: `a407dbcb07c8ca1ce82e8d216224ed5c8fec880e2683435916914cf1a0f77fac`. Release unsigned SHA-256: `5c4a5709d2fc53bc9444b76810115142beb8f8b2238396af8b80a4934b82b72b`. Debug có fixture N4; Release không có fixture. APK tương ứng tại `app/build/outputs/apk/debug` và `app/build/outputs/apk/release`.

### Kết quả thử emulator trong Final QA

- Có emulator37.2.13, Android37 Google Play x86_64, WHPX hoạt động. AVD QA đặt riêng trong `app/build/n4-final-qa/avd`, không sửa SDK hay project config. Lượt RAM1536MB/720×1280 đã boot xong (`Boot completed in 117516 ms`); ảnh chẩn đoán hệ thống có trong `app/build/n4-final-qa/screenshots`.
- ADB chuyển từ offline sang **unauthorized**; thử reconnect, restart ADB, tùy chọn emulator hỗ trợ và console của AVD QA vẫn không hoàn tất quyền kết nối. Cài APK trả `adb.exe: device unauthorized` tại `device-install.log`; lệnh instrumentation bị từ chối cùng lỗi tại `device-tests.log`.
- Vì APK **chưa cài/chạy được trên emulator**, 9 bài N4 instrumentation **chưa chạy**, không có screenshot ứng dụng N4 và không có số đo profiler/frame/leak. Ảnh `Screenshot_1796666642.png` là hộp thoại xác thực ADB của Android, không phải UI sản phẩm và không dùng thay kết quả nghiệm thu.
- Đã dừng các process emulator QA do phiên này tạo, kể cả console test trên loopback; không để helper/service thử nghiệm chạy nền. Có thể dùng thiết bị đã được Android Studio/ADB cấp quyền để chạy lại `verify.ps1 -WithDevice`.

## Lượt triển khai trước Final QA — lưu lịch sử

Các số liệu 31 test/52 warning và trạng thái thiết bị trong các mục bên dưới là **baseline trước đợt QA**, không phải số liệu bàn giao mới nhất. Manual acceptance matrix vẫn là các trường hợp phải nghiệm thu với provider/thiết bị thật.

## Môi trường và phạm vi

Windows/PowerShell, repository `D:\AndroidMessageApp`. Giữ AGP/Gradle/SDK/Java source theo baseline. Không có backend hoặc implementation HTTP/session/socket thật trong repository. Đã có Android SDK và system image, nhưng `adb devices -l` trả danh sách trống; emulator chưa có AVD, command-line avdmanager không được cài. Không thay cấu hình SDK của nhóm để giả lập kết quả thiết bị.

## Build

Lần xác minh cuối qua `docs/n4/verify.ps1` đã kết thúc với exit code 0 và BUILD SUCCESSFUL. Debug APK, release APK, Android test APK, unit tests và lint đều qua. Release vẫn unsigned theo cấu hình repository.

Các lỗi phát hiện và đã sửa trong quá trình biên dịch/lint: suy luận generic Java ở ConversationViewModel, Android JSONObject không có similar(), overload URLDecoder cần API 33, XML dùng android:tint thay app:tint. Không disable validation/lint, không nâng minSdk hoặc comment bỏ code để qua build.

## Unit test và consumer contract test

JUnit kiểm tra code production về:

- Unicode code point, chuỗi trắng/Unicode whitespace, 2–10 poll options, group 100 người và loại actor/duplicate member.
- Giữ idempotency key và payload qua timeout/restore; từ chối retry khác nội dung.
- Dedup event có giới hạn và cạnh tranh đa luồng.
- Decode DTO đầy đủ, phân biệt required-null với absent, không coerce kiểu bool/number, cursor opaque và giữ nguyên thứ tự/unread.
- Quyền OWNER/ADMIN/MEMBER; người tạo poll được đóng poll.
- Version cũ, terminal Call và closed Poll không hồi sinh; connectedAt là mốc thời lượng.
- Signal union, SDP UTF-8 64 KiB, candidate 4 KiB và negotiation cũ.
- Presence UNKNOWN không có lastSeen; ICE config hết hạn/sai scheme bị chặn trước capture.
- HTTP method/path/body đúng contract; không actorId/senderId; success/null/error envelope.
- GET single-flight, cancel từng consumer, callback trễ sau close, không tự retry write.
- Timeout sau commit và retry group giữ nguyên wire payload/key; request poll/call đúng endpoint.
- RATE_LIMITED tôn trọng Retry-After, không phát thêm request trong cooldown.

Đây là consumer test với fixture và transport stub, không phải provider test hoặc chứng nhận backend đã tích hợp.

## Lint

Lint cuối: **0 error, 52 warning, 3 hint**. Còn warning về dependency mới hơn, tài nguyên chưa dùng, overdraw/RTL/plurals và baseline cũ. Không tự nâng phiên bản chung hoặc sửa layout N3/N5. Báo cáo đầy đủ: `app/build/reports/lint-results-debug.html` và SARIF cùng thư mục. Không suppress hoặc tắt lỗi để có kết quả này.

## Instrumentation và thiết bị

Đã viết và biên dịch `N4LifecycleInstrumentedTest` (2 bài): rotation giữ graph/controller/ListAdapter, MEMBER không có action quản lý nhóm. **Chưa chạy** do không có device/AVD kết nối. `assembleDebugAndroidTest` chỉ chứng minh test APK biên dịch, không chứng minh assertion runtime đã qua.

Chạy khi có thiết bị:

```powershell
.\docs\n4\verify.ps1 -WithDevice
```

## UI, accessibility và hiệu năng

- Source dùng theme Material3 DayNight hiện tại, ViewBinding, XML, string/dimension resources, chạm >=48dp, avatar có clip, ellipsize, cuộn cho call landscape/font lớn và contentDescription/stateDescription phù hợp.
- Poll progress và incoming fade kiểm tra areAnimatorsEnabled; RecyclerView bỏ item animation khi animator bị tắt.
- Decode/network chạy worker; camera/signaling trên media executor. Controller giữ PC qua rotation; renderer theo surface lease, có cleanup main/native worker.
- Đã review lifecycle/callback/threading và sửa UI callback shared port về main, renderer ownership, logout/access cleanup, ICE mới trước renegotiation.
- **Chưa nhìn UI trên emulator/thiết bị, chưa kiểm tra TalkBack, font 200%, dark mode runtime, leak profiler, frame timing hoặc Android Profiler.** Không có số FPS hoặc kết luận không lag.

## Security và phạm vi Git

- Chỉ sửa hai file tracked hiện có: `app/build.gradle.kts`, `app/src/main/AndroidManifest.xml`, sau xác nhận của người dùng. Shared contract mới thuộc đề xuất đã duyệt. Các file còn lại là feature/resource/demo/test/tài liệu N4 mới.
- Không thay theme, login, friend, chat, Room schema, SDK/Gradle/Java version hoặc backend. Không commit/push/reset/rollback.
- Source N4 không lưu token, không tắt SSL verification, không log SDP/ICE/PII và không có Socket.IO implementation riêng.
- Rà soát baseline và chuyển chủ sở hữu tại `SECURITY_HANDOFF.md`; không có kết luận backend an toàn vì chưa có source/provider để kiểm thử.
- `git diff --check` và scope check trong verify.ps1 được chạy lại sau build.

## Manual acceptance matrix chưa chạy

| Tình huống | Kỳ vọng cần xác minh trên thiết bị/provider thật |
|---|---|
| Group create cùng clientRequestId, timeout sau commit | Một nhóm, retry trả cùng ID; khác payload trả IDEMPOTENCY_CONFLICT |
| Poll create cùng clientMessageId | Một poll và một announcement POLL cùng transaction |
| Poll vote đổi lựa chọn/đóng cùng lúc | Số phiếu đúng, version tăng, POLL_CLOSED được hiển thị |
| Cursor đổi query hoặc snapshot hết hiệu lực | INVALID_CURSOR, refresh bằng cursor mới, không offset/sort client |
| Membership REMOVED / ROLE_CHANGED | Xóa dữ liệu/đóng màn hình ngay; API từ chối quyền cũ |
| Event trùng/đảo thứ tự/callback cũ | Không navigation/request listener trùng, không lùi phiên bản |
| Mất mạng/reconnect | Restore room lease và GET dữ liệu; không đánh dấu đã nhận theo push |
| Socket và FCM cùng gọi đến | Một notification tag/callId; GET xác minh trước hiển thị |
| Push cũ, call ENDED hoặc caller/callee không khớp | Không đổ chuông/capture, notification được dọn |
| Hai thiết bị callee cùng accept | Chỉ session thắng canControl và signal; thiết bị thua đóng media |
| USER_BUSY / CALL_TAKEN / session thua | Không tạo call/PC bổ sung, hiển thị đúng code |
| RINGING 45s, CONNECTING 30s | Server chuyển trạng thái theo deadline, client GET lại |
| ACTIVE / ENDED duration | Bắt đầu từ connectedAt, không từ ringing; ended không thay reason |
| AUDIO permission | Chỉ xin microphone, không xin camera |
| VIDEO denied / không camera | Không capture, không tự downgrade mode; callee reject PERMISSION_DENIED |
| Rotation / back stack / background | Một PC, renderer đúng Activity, timer UI dừng khi screen dừng |
| Micro / loa / camera / đổi camera | Media thực đổi đúng trạng thái, mirror đúng camera, route speaker/earpiece/wired |
| Hai máy, hai mạng, TURN relay-only | Kết nối audio/video qua relay, xác minh bằng stats/selected candidate pair |
| TURN credential hết hạn rồi reconnect | GET ICE config mới, setConfiguration rồi ICE restart; không dùng credential cũ |
| Signaling mất >30s / disconnect media | Kết thúc theo policy, dọn media và busy lock phía backend |
| Session/access revoked, logout giữa call | Camera/micro/renderer/PC/service/listener được giải phóng, UI không lộ dữ liệu |
| App chưa chạy, notification mở cold start | N3 restore session/install graph/dispatch trước route, không fake session |
| API 30 và 33–37, notification denied | Không crash do FGS type/quyền; fallback mở app hợp lệ |
| Dark/light, font lớn, landscape, TalkBack | Không overflow, chữ đọc được, control có tên và vùng chạm đúng |
| Leak/frame/profile trong call dài và paging dài | Không giữ Activity/capture sau end; ghi số liệu thực tế |

## Phần chưa hoàn tất nghiệm thu/tích hợp

N3/N5 phải cung cấp implementation ports và bootstrap; N1/N2 phải triển khai/provider-test API, signaling, FCM và TURN. Các kiểm thử trong bảng trên còn mở. Source MediaEngine là WebRTC thật, nhưng không có kết quả media E2E để nghiệm thu gọi thoại/video. Không dùng FakeMediaEngine/FakeSession để thay thế việc này trong Integration Mode.

## Kết quả cuối

| Kiểm tra | Kết quả thực tế |
|---|---|
| :app:assembleDebug | PASS |
| :app:assembleRelease | PASS, unsigned APK |
| :app:assembleDebugAndroidTest | PASS, chưa chạy trên device |
| :app:testDebugUnitTest | PASS: 31 bài, 0 failure, 0 error |
| ApiConsumerContractTest | 9 bài N4 PASS |
| InputAndIdentityTest | 7 bài N4 PASS |
| ModelConsumerContractTest | 14 bài N4 PASS |
| ExampleUnitTest baseline | 1 bài PASS |
| :app:lintDebug | PASS: 0 error, 52 warning, 3 hint |
| Git diff whitespace và allowlist ownership | PASS |
| Đóng gói fixture | Debug APK có assets/n4/fixtures.json; release không có |
| Manifest release | Có N4CallService; không có N4DemoActivity |
| Kiểm tra source N4 | Không TODO/FIXME, logging nhạy cảm hoặc import MessageActivity/LoginActivity/socket implementation |
| adb devices -l | Không có thiết bị; không chạy connected tests |
| Commit/push | Không thực hiện; HEAD giữ nguyên 86fc6da |

Có 114 file mới và 2 file tracked chỉnh sửa. Danh sách đầy đủ ở FILE_INVENTORY.md. Unit test N4 là 30 bài; 1 bài còn lại thuộc baseline. Không cộng hai bài instrumentation chưa chạy vào số bài PASS.
