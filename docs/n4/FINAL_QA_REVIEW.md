# Final QA & Code Review N4 — 08/12/2026

> **Báo cáo lịch sử (snapshot HEAD `86fc6da`, 08/12/2026).** `README_N4.md` đã được người dùng xóa có chủ đích và không được khôi phục. Hướng dẫn hiện hành ở cuối tài liệu dẫn tới README/ARCHITECTURE/CHECKS/RUNTIME hiện có. Kết quả dưới đây là local tại snapshot, không phải nghiệm thu release hiện tại.

**Cập nhật sau kiểm thử điện thoại:** xem [DEVICE_QA_REPORT.md](DEVICE_QA_REPORT.md). Đã sửa3 lỗi UI thực tế và chạy **16/16 test Android PASS** trên Android14/API34; Debug/Release/JVM/Lint đã kiểm tra lại. Các nhận xét “chưa chạy trên thiết bị/không có screenshot” trong bản review ban đầu bên dưới là lịch sử trước khi người dùng cấp kết nối. Media thật/hai thiết bị/backend vẫn chưa được nghiệm thu.

## Kết luận và phạm vi

Đã rà soát toàn bộ 114 file mới và 2 file tracked sửa của lượt triển khai trước, đọc lại hợp đồng 512 dòng tại `D:\Hop_dong_tich_hop_v1.md`, đối chiếu repository, manifest, Gradle, ports, DTO, endpoint, quyền, route và demo. Source N4 đã được sửa các lỗi lifecycle/race/schema/UI có thể xác định từ code. Debug, Release unsigned, test APK, 38 test JVM và Lint đã qua; Lint giảm 52 → 29 warning, 0 error, giữ 3 hint. Chưa thể nghiệm thu toàn bộ sản phẩm hoặc media thật chỉ từ các kết quả này.

Sổ từng file: [FILE_REVIEW_LEDGER.md](FILE_REVIEW_LEDGER.md). Phân tích từng warning/hint: [LINT_FINAL_REVIEW.md](LINT_FINAL_REVIEW.md). Danh sách file hiện tại: [FILE_INVENTORY.md](FILE_INVENTORY.md).

Đây là đợt sửa lỗi/kiểm thử, không bổ sung nghiệp vụ mới, không sửa backend và không đổi public shared interface hoặc wire schema. Không git add/commit/push/merge/PR/upload. HEAD vẫn `86fc6da`, branch `feature/n4-conversations-groups-calls`.

## Hai file tracked đã chỉnh ở lượt triển khai trước

| File | Mục đích cụ thể | Giới hạn |
|---|---|---|
| `app/build.gradle.kts` | Khai báo trực tiếp lifecycle-livedata/viewmodel 2.10.0, SwipeRefreshLayout 1.2.0, WebRTC 150.7871.09; JSON 20250517 chỉ JVM test; đưa fixture debug vào test resources. | Đã được người dùng duyệt; không đổi SDK 37/min30, Java source11, AGP9.5.2, Gradle9.6.0, signing, launcher hoặc dependency hiện có. |
| `app/src/main/AndroidManifest.xml` | Quyền internet/micro/camera/audio/foreground service/notification, phần cứng camera/micro optional; N4Activity, CreateGroupActivity và N4CallService không exported; type microphone/camera. | Đã được duyệt; giữ LoginActivity launcher và theme/account/chat/Room. Không thêm overlay/full-screen alarm hoặc capture từ push. |

SHA-256 của cả hai file **không đổi so với đầu đợt Final QA**. Không thêm dependency nào trong QA. Không sửa file nghiệp vụ N1/N2/N3/N5 hoặc catalog chung. Tên ConversationRepository/Adapter cũ phục vụ Room local; model N4 giải mã hợp đồng HTTP khác cấu trúc nên không thể dùng thay nhau. Không tìm thấy implementation auth/socket/chat/storage mới trong N4; `PeerConnectionFactory/PeerConnection` chỉ nằm trong feature/calls/media.

## Đối chiếu chức năng

“Có source” dưới đây có nghĩa đã có implementation và biên dịch, không có nghĩa đã chạy với provider thật.

| Phạm vi N4 | Source có | Kiểm chứng / còn cần nghiệm thu |
|---|---|---|
| Conversations | List, avatar qua port, summary/time/unread server, pin/mute/hidden, presence theo privacy, search debounce, refresh, cursor, DIRECT, loading/empty/error | Consumer kiểm wire/cursor/order/unread; luồng thật cần HTTP/session N3. |
| Picker / navigation | Đúng 8 route N4, Chat qua Navigator, result hoặc cancel, entry start/open/incoming | Registration giới hạn route N4; callback process death cần N5 coi request dở là cancel. |
| Groups | Create multi-select, tên/ảnh qua attachment port, members paging, add/remove, role, transfer, leave; giới hạn100 incl actor | Unit role/input/idempotency; avatar demo chỉ mô phỏng ID, upload thật do host cung cấp. |
| Polls | Create 2–10 options, 200/100 code point; vote/change/close, progress/count, version guard, realtime GET | Consumer wire/DTO/version; transaction announcement POLL và concurrent vote/close cần provider N1/N2. |
| Calls UI/history | Audio/video/start/incoming, mic/camera/speaker/switch, history/retry, duration connectedAt | UI/demo media tách release. Không coi FakeMediaEngine là gọi thật. |
| WebRTC / lifecycle | PeerConnection thật, SDP/ICE, caller offer, STUN/TURN từ API, ICE refresh/restart, renderer lease, foreground service, end/logout/revoke cleanup | Build với AAR native thật; chưa có cuộc gọi media E2E, hai mạng, relay TURN hoặc đo rò rỉ native. |
| Incoming | Push/socket cùng GET Call, check actor/conversation/canControl/expiry, callId notification tag; không capture nền từ push | FCM dispatcher/session cold start và quyền notification phải do N3 phối hợp; chưa provider-test. |

Không phát hiện thiếu màn hình nghiệp vụ N4 bắt buộc ở mức source. Các phần **chưa hoàn tất integration**: bootstrap chính chưa inject N4; Java ports Mốc 0 chưa đầy đủ kiểu `V1Event`/`TransportError` (hiện event JSONObject validate và lỗi ApiError); route N3 toàn app chưa có; shared implementations session/HTTP/realtime/attachment chưa có. Đây là khoảng trống tích hợp thực, không đánh dấu “đã hoàn thành” chỉ vì có fake. Không tự đổi shared contract trong QA.

## Các lỗi phát hiện và đã sửa

| Nhóm | Lỗi / tác động trước sửa | Sửa trong N4 |
|---|---|---|
| Access / callback trễ | Trang conversation đang tải có thể đưa nhóm vừa bị xóa quyền trở lại list | Cancel page/invalidation và tombstone conversationId; callback cũ và page sau không khôi phục item bị thu hồi. |
| Access / room | ACK subscribe bị từ chối bị bỏ qua | Room failure có token lease, chuyển lỗi cho Group/Poll; xóa dữ liệu, cancel reads/write/room; bỏ ACK trễ sau lease đóng. |
| Call accept | GET verify cũ có thể tiếp tục authorize sau projection ENDED mới hơn | So state/id/version hiện tại sau apply trước accept, không mở service từ phản hồi đã lỗi thời. |
| Call end | Camera/micro còn mở khi HTTP end chậm hoặc offline | End dừng media/service ngay, giữ server state riêng; chặn resume trong khi ending; cleanup permission loss ngay. |
| Call service | onDestroy của service cũ có thể đóng media của service mới | Service ownership token; chỉ owner hiện tại được dừng controller. |
| Native cleanup | Một exception khi dispose có thể bỏ qua tài nguyên còn lại | Cleanup từng resource độc lập, giải phóng capturer/PC/tracks/sources/texture/factory/EGL/audio; bảo toàn interrupted flag. Chưa đo native leak. |
| Signal / revoke | Subscription ACK signal tích lũy, ACK cũ còn ảnh hưởng sau stop | Giới hạn queue128, remove hoàn tất, cancel khi stop; generation/negotiation/callId/peer và lỗi access/CALL_TAKEN dừng media. |
| State / schema | Null success envelope không kiểm data:null; add/transfer bỏ qua schema members | Decoder phân biệt null/object/absent, validate Member[] theo đúng response contract; GET/action đối chiếu entity ID. |
| State / versions | Projection version cao nhưng đổi participant/mode hoặc poll conversation có thể thay dữ liệu | Chặn thay immutable identity; giữ ENDED/closed terminal; stale poll GET và call deadline reconciliation có giới hạn, không tự tạo ENDED. |
| Callback / request | Callback duplicate ở shared port hoặc decode khi executor vừa shutdown có thể lặp UI/crash | Guard hoàn tất một lần; bỏ callback sau cancel/clear; shutdown race chỉ được bỏ khi API đã đóng. |
| Rotation / privacy | Option rows dùng cùng view ID có thể ghi đè question/options khi restore; draft phiên trước có thể còn saved state | SavedStateHandle khôi phục từng field; tắt hierarchy save của dynamic rows; scope draft theo sessionId; factory dùng CreationExtras hiện tại. |
| UX / validation | Delete option bị bật lại ở min2; nullable group name; 422 giữ draft key không cần thiết | Min2 vẫn khóa delete, validation trước trim; chỉ bỏ key sau lỗi validation422 xác định, giữ nguyên key/payload qua timeout/5xx. |
| Memory / optional read | Auxiliary presence/history read giữ completed subscription, tên search lưu toàn bộ vào Bundle | Dọn slot khi hoàn tất; cache presence bounded200; chỉ persist tên được chọn. |
| UI / accessibility | Overdraw, thiếu end padding, plural string, label option trùng, checkbox ở single-select | Surface window một lần, ripple foreground; RTL/plurals; option label chỉ xuất hiện một lần; single-select ẩn checkbox; pending retry/search error/call reason rõ hơn. |
| Navigation | Enum complement có thể chiếm route tương lai ngoài N4 | Đăng ký tường minh đúng 8 route N4; giữ title hidden sau rotation. |

Các drawable XML/style/dimens có thay đổi định dạng khi chuẩn hóa XML, không đổi hình icon, số đo hoặc theme chung. Lint không bị suppress/disable. Không có TODO thay chức năng bắt buộc.

## Build / test thực tế

Lệnh: `docs/n4/verify.ps1`, kết thúc `BUILD SUCCESSFUL`, exit0; log tại `app/build/n4-final-qa/verify-final.log`.

| Kiểm tra | Kết quả |
|---|---|
| assembleDebug | PASS — `app/build/outputs/apk/debug/app-debug.apk` |
| assembleRelease | PASS — `app/build/outputs/apk/release/app-release-unsigned.apk`, chưa ký phát hành |
| assembleDebugAndroidTest | PASS — test APK biên dịch |
| testDebugUnitTest | PASS 38 bài, failure0/error0: 37 N4 + 1 baseline |
| ApiConsumerContractTest | 14 PASS |
| ModelConsumerContractTest | 16 PASS |
| InputAndIdentityTest | 7 PASS |
| Lint Debug | PASS: 0 error, 29 warning, 3 hint (trước QA52 warning) |
| APK isolation | Debug có `assets/n4/fixtures.json`; Release không có fixture, fake Java chỉ ở source set debug |
| XML / Git scope | XML n4_ parse được; git diff --check và allowlist PASS; HEAD không đổi |

Bổ sung 7 bài JVM so với baseline31: strict null/members envelope, duplicate callback, executor shutdown, entity response mismatch, immutable Call/Poll identity. Consumer tests chạy code production với fixture/stub, không phải provider tests xác nhận backend.

Android test hiện có 9 bài N4: rotation controller/list; MEMBER phải tải xong members mới assert permission; poll question/options riêng sau recreate; end-before-response và old service token; permission loss; stale accept; removed group/late page; denied room/late members; lease dedup/late ACK. `SpyMedia` trong test lifecycle không capture hoặc truyền âm thanh/video.

## UI/UX, animation và giới hạn thiết bị

Không có skill Android Native/UI/UX/Animation tương ứng được cài trong catalog; không giả định đã dùng skill và không dùng web UI thay XML. Review native Material3 DayNight của nhóm, icon24dp, spacing resource, touch target >=48dp, input/error accessibility, cuộn/IME insets và animator duration scale. Không thay theme chung hoặc tự ép accent dự phòng lên app.

Máy có emulator37.2.13, system image Android37 Google Play x86_64 và WHPX usable. Đã tạo AVD QA tách biệt trong thư mục build bị Git bỏ qua; không đổi SDK/Gradle dự án. Các lần boot đầu bị ADB offline và system_server restart trong điều kiện host gần cạn RAM. Sau khi dừng Gradle daemon, AVD1536MB/720×1280 đã boot xong nhưng ADB unauthorized. Các nỗ lực reconnect/xác thực không thành công; `adb install` và instrumentation đều bị từ chối. Đã dừng emulator/helper do QA tạo. Log chi tiết ở QA_REPORT.md và `app/build/n4-final-qa`.

Không có screenshot ứng dụng, không có kết quả connected instrumentation, chưa xác nhận light/dark/keyboard/rotation/scroll trên thiết bị. Ảnh diagnostic chỉ là dialog ADB Android. Các kiểm tra source và test đã biên dịch không thay thế bước này. Chưa có Android Profiler/frame timing/TalkBack/font200%/native leak measurement, không có tuyên bố FPS hoặc animation “không lag”.

## Các việc cần phối hợp và chưa thể nghiệm thu

| Thành viên | Việc cần thực hiện |
|---|---|
| N1 | Provider test group/poll/call idempotency + transaction/permission; call busy/45s/30s/connected hai bên; canControl/session, revoke và TURN short credential. |
| N2 | Gateway xác thực signal đúng selected peer session; ACK/cancel/rate limit; event sau commit, socket+FCM dedup; upload GROUP_AVATAR stream/MIME/size/access. |
| N3 | Chốt typed Java ports và route chung; inject integration graph sau session restore; HTTPS/auth refresh/cancellation; notification permission và cold start; xử lý plaintext password/Room main-thread/backup/exported entry trong SECURITY_HANDOFF.md. |
| N5 | Một RealtimeClient connection, room lease ref-count/reconnect/ACK; Chat route + picker; lọc messages theo conversation trong baseline; không nhận fake từ N4 integration. |

Cần nghiệm thu trên thiết bị: toàn bộ UI light/dark, keyboard/font/landscape/rotation, empty/error/loading, flow picker/cancel; permission deny/revoke, background/process death/session switch; media hai máy/hai mạng/relay-only TURN; audio route và camera switch; profiler/long-call/paging. Tính đúng deadline/clock lệch giờ vẫn phụ thuộc server là nguồn trạng thái cuối cùng.

## Mở và kiểm thử từng màn hình

Cài Debug APK vào thiết bị Android >=30 đã được ADB cấp quyền, mở launcher **N4 Demo**. Đây là dữ liệu mô phỏng, không thay backend hay Room của nhóm. Gỡ/cài lại Debug APK để reset fixture nếu đã chỉnh dữ liệu trong demo.

| Màn hình / luồng | Cách mở trong Demo | Điểm cần kiểm tra thủ công |
|---|---|---|
| Danh sách hội thoại | Hub → Trò chuyện | Preview/time/unread, menu từng hàng, pull refresh, tìm nhanh, query không có kết quả, bỏ query. |
| Hidden | Menu toolbar danh sách → hội thoại đã ẩn | Mở lại hội thoại, đổi hidden title và xoay màn hình. |
| DIRECT / chọn người | Menu toolbar → trò chuyện mới | Single-select không có checkbox; Chat chỉ báo đích N5 chưa nối trong demo. |
| Tạo nhóm | Menu toolbar → nhóm mới | Nhập tên, chọn nhiều người, chip bỏ chọn, min/max members, nhấn tạo liên tiếp, xoay khi đang nhập. |
| Group OWNER | Menu hàng “Đồ án Lập trình Mobile” → thông tin nhóm | Tên, avatar qua port, thêm/xóa, đổi role, chuyển owner, leave confirm. |
| Group ADMIN | Hàng “Bạn thân cuối tuần” → thông tin nhóm | Có quản lý MEMBER; không có quyền owner/đổi role/transfer. |
| Group MEMBER | Hàng “Ôn thi Android” → thông tin nhóm | Không có action quản lý; leave vẫn theo contract. |
| Chọn nhiều người | Tạo nhóm hoặc Add members | Search, selected chips, BottomSheet/keyboard, cancel không tạo request ghi. |
| Tạo poll | Menu hàng GROUP → tạo bình chọn | Câu hỏi riêng từng option, 2–10 options, text dài/Unicode, min2 khóa xóa, xoay giữ bản nháp. |
| Poll mở / đóng | Menu Hub → poll mở hoặc đã đóng | Vote/change, counts/progress/selection, confirm close; poll đóng không vote. |
| Picker | Menu Hub → chọn hội thoại | Chọn trả ID một lần; Back trả cancel; không mở Chat thay cho callback. |
| Call history | Menu Hub hoặc menu hàng → lịch sử | Incoming/outgoing/missed/declined, voice/video, duration, redial. |
| Audio / Video | Menu DIRECT “Quốc Bảo” → gọi thoại/video | Xin quyền đúng mode, từ chối quyền, start/end, controls chỉ khi media ready; nhãn mô phỏng phải hiện. |
| Incoming | Menu Hub → mô phỏng cuộc gọi đến | Accept/reject/expired, không tự bật capture; fake chỉ phục vụ UI. |

Với mỗi màn hình: thử theme hệ thống Light/Dark, portrait/landscape, font lớn, bàn phím, Back và reopen. Kiểm tra ripple/scroll/progress khi animator scale bình thường và bằng0; không dùng cảm nhận này thay số đo FPS. Loading/network error/reconnect/room revoked và media thật cần provider hoặc transport test có điều khiển; demo mặc định không giả vờ rằng mạng thật đang hỏng.

Chạy hồi quy thiết bị sau khi `adb devices -l` có trạng thái `device`:

```powershell
.\docs\n4\verify.ps1 -WithDevice
```

## Hướng dẫn hiện hành

`README_N4.md` đã bị xóa theo ý định của người dùng; không khôi phục file này. Dùng các tài liệu hiện có:

- Domain và endpoint APK: [README gốc](../../README.md), [ARCHITECTURE](../ARCHITECTURE.md). Endpoint lấy từ Gradle property `appApiBaseUrl` (mặc định `https://luaniikvi.online/api/v1/`), override bằng `-PappApiBaseUrl=...`.
- Provider env (push/email/TURN): [PUSH.md](../../server/PUSH.md) và các phần cấu hình tương ứng trong README gốc. Không ghi credential thật vào tài liệu.
- Kiểm tra và phục hồi: [CHECKS.md](../../server/CHECKS.md), [RUNTIME.md](../../server/RUNTIME.md). Kết quả local không thay thế thiết bị thật, provider thật hoặc CI remote.

Các nhận xét về demo/fake media trong báo cáo này giữ nguyên trạng thái lịch sử; chúng không xác nhận APK chính hoặc backend production đã được nghiệm thu.
