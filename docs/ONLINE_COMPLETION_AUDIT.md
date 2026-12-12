# Việc cần làm để AndroidMessageApp dùng online hoàn chỉnh

Ngày kiểm: **12/12/2026**, Asia/Bangkok. Nhánh **integration**, HEAD khi bắt đầu `08e5001`. Mục tiêu triển khai: **máy Windows hiện tại là host, Cloudflared đưa `https://luaniikvi.online` về `http://localhost:3101`**. Báo cáo này tập trung app chính và backend tích hợp, không lấy demo/mock làm nghiệm thu.

## 1. Kết luận hiện tại

**Tunnel hoạt động được; hệ thống chưa được vận hành thường trực và chưa đủ điều kiện tuyên bố hoàn thiện.** Khi bắt đầu kiểm, không có listener ở port 3101; domain trả 502 cho health/ready/API/Socket.IO. Khi chạy backend tích hợp với PostgreSQL audit riêng, HTTPS public, đăng ký/login, WebSocket có xác thực, gửi/nhận text, idempotency, AAC upload/download và logout/revoke đều pass. Sau kiểm, backend tạm đã dừng và DB audit được xóa: đây không phải deployment được bàn giao.

Đã có nền tảng thật: backend N1+N2, giao tiếp HTTP/Socket.IO, session, chat/file/AAC, chat persistence và push outbox. Không cần viết lại toàn bộ app. Những phần chặn hoàn thiện nằm ở deployment bền vững, lỗi phục hồi/persistence, provider thật, nghiệm thu APK và chất lượng các gate.

Quy ước: `[ ]` chưa hoàn tất; `[/]` đã làm một phần/còn thiếu kiểm chứng; `[X]` đã đủ bằng chứng cho chính mục đó. **Các việc cần làm bên dưới chưa có mục nào được coi hoàn tất chỉ vì đã có source/test.** P0 = chặn online hoặc nguy cơ mất/hiện sai dữ liệu; P1 = bắt buộc trước bàn giao; P2 = chất lượng/vận hành trong phạm vi đã chốt. “Xác nhận” chỉ dùng cho hành vi đã tái hiện hoặc đường mã trực tiếp; “cần kiểm” không đồng nghĩa đã thấy lỗi xảy ra.

## 2. Phạm vi quét và giới hạn bằng chứng

- Inventory đọc UTF-8 và lập hash cho **581 file văn bản / 68.045 dòng** trong `server/src`, `server/tests`, `server/migrations`, `android`, `app/src`, `scripts`, `infra`, `.github`, `contracts`; 11 file binary được loại khỏi phân tích văn bản. Có đối chiếu thêm root/module Gradle, package manifests, cấu hình và tài liệu vận hành. Không đếm `node_modules`, `dist`, `build`, `.gradle`, `.git`, ảnh slide như source cần review.
- Ba phiên `codex-deep`, model `deepseek-v4.1-flash-1017`, rà theo Android/backend/vận hành; orchestrator kiểm các đường production và tái hiện lỗi. Review trực tiếp tập trung entrypoint/callers/persistence/provider/lifecycle và test liên quan; các phần còn lại quét inventory, cấu trúc và tìm kiếm. **Chưa có review thủ công toàn bộ 581 file**; inventory toàn cây không phải chứng nhận mọi dòng đã được chứng minh đúng. Kết luận có hành vi/file cụ thể, còn đường chưa chạy ghi riêng.
- Có thay đổi local sẵn trước lượt này ở `ChatRepositoryTest.java`, `server/src/maintenance/retention.ts`, checklist cũ và `connected-id09.log`. Kết quả test là **working tree hiện hành**, không tự gán tất cả cho HEAD. Báo cáo không sửa/stage các thay đổi đó.
- Android thực tế trong lượt dùng **AVD riêng `emulator-5580`, API 37**. Không sử dụng/xóa dữ liệu emulator `5554`. Không có hai điện thoại thật, hai mạng độc lập, credential FCM/email production hoặc TURN public đã nghiệm thu.
- Các test public dùng account ngẫu nhiên `@example.invalid`, DB UUID tách biệt và secret ngẫu nhiên chỉ trong tiến trình. Không dùng/reset DB dev đang có, không lấy token từ DB để giả delivery email. TLS/hostname verification giữ nguyên cho public HTTPS.

## 3. Test đã chạy lại trong lượt này

| Kiểm tra | Kết quả thực tế | Điều không được suy ra |
| --- | --- | --- |
| Public trước khi bật origin audit | Local 3101 connection refused; public health/ready/me/polling **502** | Tunnel DNS có mặt không có nghĩa backend đang phục vụ |
| Public với artifact origin audit | `/health` 200, `/ready` database connected, thiếu token 401, ba account đăng ký và login pass | Không phải chứng nhận deployment lâu dài |
| Socket.IO public | `/v1`, **WebSocket trực tiếp có xác thực**, subscribe và `message.created` đúng ID pass | Không chứng minh mọi OEM, proxy idle hoặc 24h reconnect |
| Chat public | TEXT tiếng Việt, gửi lại cùng `clientMessageId` trả cùng message; outsider bị 404; AAC FILE upload/gửi/download đúng SHA-256; logout rồi token bị 401 | Client test này là Node qua Internet, không phải hai APK thật |
| `npm run check:offline` | **PASS**: lint/typecheck/contracts/scripts/domain/runtime/messaging/build | Suite maintenance không nằm trong gate này |
| PostgreSQL gate mặc định | Hai lần bị kẹt ở runner messaging; đã dừng cây tiến trình test do lượt này tạo. Không ghi PASS cho hai lần đó | Gate từng pass trước đây không bảo đảm lần hiện tại ổn định |
| Messaging PostgreSQL chạy tuần tự | **31/31 PASS**, `--test-concurrency=1 --test-timeout=60000` | Cần sửa/kiểm runner mặc định và cleanup, không chỉ né lỗi bằng báo cáo |
| Server PostgreSQL chạy riêng | **26/26 PASS** bằng `npm run test:server`; N1 smoke 8 và migration 3 cũng pass trước đoạn gate bị kẹt | Không đổi kết quả toàn lệnh `check:postgres` thành PASS khi lệnh đó chưa kết thúc đúng |
| Maintenance riêng | **4 PASS / 1 FAIL**: session retention actual 3, expected 2 (`retention.integration.test.ts:154`) | Không tự sửa expected để biến thành pass trước khi chốt policy |
| Main APK HTTPS local | **PASS 4 phase**: launcher/login/list/chat/profile/People/settings/logout/relogin; lưu phiên; force-stop/restore không login lại; mất kết nối login rồi retry | Harness dùng localhost TLS riêng, không chứng minh APK release qua domain hoặc provider |
| Reset-token instrumentation trên AVD | **FAIL 1/1**: token field còn hint `[passwordAuto]`, `inputType=145`, tại `ResetTokenPrivacyAndroidTest.java:26` | Chưa đi tiếp được tới mọi assertion recreation; không khẳng định token đã rò thực tế |
| Android JVM + release | **42 suite / 410 test / 0 failure/error/skipped**, `:app:assembleRelease` PASS | Không thay instrumentation, ký release, upgrade hay phần cứng |
| Docker mới | Build `android-message-runtime:online-audit-20261212` PASS; default CMD auth/chat/socket và SIGTERM **1/1 PASS** | Chưa có restart policy/cold-boot/volume/secret/provider trên host nghiệm thu |
| Fault probe push | Ba trường hợp device DB lỗi, policy DB lỗi, auth provider lỗi đều kết thúc job `delivered` với **0 giao thành công** | Đây là lỗi state/retry, không chỉ thiếu credential |
| Load smoke | 10 user / 20 socket / 10.000 tin nền / 100 logical retry, cửa sổ cấu hình 45s; API p95 **375ms**, peer p95 **93ms**, 0 error/429, idempotency và receipt quiescence pass | Local in-process, không qua tunnel; không phải load 30 phút hoặc soak 24h |
| `npm audit --omit=dev` | Root package 0; messaging báo **2 high** trong chuỗi `engine.io-client → ws` | Hai mục audit liên quan cùng advisory, không phải hai khai thác độc lập đã tái hiện |

Kết quả load: 300 lượt gửi trong pha đo, 71 mẫu API nhỏ, 300 mẫu peer; 100 logical send reconcile có đúng 100 hàng. Receipt về yên sau khoảng 4,1s. Số RAM ngắn hạn 107,2→130MB RSS, heap 34,5→35,5MB không được dùng để kết luận không leak sau 24h. `send-to-visible` ở harness là event đến socket peer, chưa đo render Android.

Các log kiểm mới ở `.git/codex-orchestrator/online-*` là dữ liệu local tạm; kết quả chính được chép vào file này để không phụ thuộc log tạm khi bàn giao.

## 4. P0 — Làm cho máy host thực sự phục vụ và bảo toàn dữ liệu

### HOST-01 — Chạy backend thường trực trên 3101

- [ ] **Xác nhận lỗi vận hành:** lúc kiểm không có process nghe 3101. Cloudflared đang là Windows service **Running / Auto**; còn backend chưa có deployment thường trực được xác nhận. Không cần đổi tunnel sang một hostname mới để chữa lỗi này.
- Việc làm: chọn một cách chạy backend tích hợp cố định trên máy này: Node artifact dưới service/supervisor Windows, hoặc Docker service đã cấu hình tự phục hồi. Ghi tài khoản chạy, working directory, Node version, env file ngoài Git, port, start/stop/restart và nơi xem log. Không dùng `dev:n1`/mock/watch terminal làm production.
- Căn cứ: [runtime](../server/src/bootstrap/runtime.ts), [runtime guide](../server/RUNTIME.md), [compose](../infra/compose.yml). Compose hiện server nằm sau profile `server`, chưa có `restart:` cho server/PostgreSQL; DB đang chạy không đồng nghĩa service server được bật.
- Đóng khi: reboot host có kiểm soát → DB sẵn → server 3101 lên → domain health/ready 200; kill tiến trình server rồi supervisor tự khôi phục; API/Socket.IO vẫn dùng được mà không mở Android Studio/terminal thủ công.

### HOST-02 — Chốt DB dùng thật, secret và migration

- [ ] Chọn rõ container/DB/volume dành cho người dùng; máy đang có nhiều DB test/dev nên không được suy đoán DB nào là production. Phiên shell audit không có `DATABASE_URL`/`ACCESS_TOKEN_SECRET`, repo không có `infra/n1.local.env`; điều này chỉ chứng minh nguồn env hiện chưa được bàn giao, không chứng minh secret không tồn tại ở nơi khác.
- Cấp secret ngẫu nhiên bền vững ngoài Git, role runtime tối thiểu quyền, role migration/test riêng; không đổi secret mỗi lần reboot nếu muốn giữ session. Không để runtime dùng admin DB test. Migrate đủ **D_0001–D_0006, M_0001–M_0004** và xác minh checksum trước rollout.
- Căn cứ: [config](../server/src/foundation/config.ts), [migrations](../server/migrations), [migration CLI](../scripts/db/migrate.ts). Không sửa SQL đã áp dụng hoặc reset/drop DB đang giữ dữ liệu để vượt lỗi.
- Đóng khi: restart container/host giữ text, file bytes, user và session đúng policy; URL/secret không xuất hiện trong Git, log hoặc command public; `/ready` cùng ledger/checksum đúng trên chính DB triển khai.

### HOST-03 — Hoàn thiện artifact Node chạy trực tiếp

- [ ] **Đã tái hiện:** `npm run build` xong nhưng khởi động artifact trên host thất bại `ERR_MODULE_NOT_FOUND: @fastify/multipart` từ `dist/server/src/messaging/index.mjs`. Cài production dependency ở `dist/server/src/messaging` xong thì entrypoint tích hợp chạy public được. Đây là bước triển khai còn thiếu trên host, không phải tunnel lỗi.
- Việc làm: tạo quy trình build/install artifact tái lập gồm dependency root và dependency nested tại đúng layout; hoặc dùng Docker image đã package đúng. Cập nhật lệnh start host để không ngầm phụ thuộc `node_modules` của source/test. Pin lockfile và xác nhận production install sạch.
- Căn cứ: [package-runtime](../server/scripts/package-runtime.mjs), [Dockerfile](../server/Dockerfile), [artifact test](../server/tests/server/runtime-artifact.test.ts).
- Đóng khi: copy đúng artifact sang thư mục sạch, install theo runbook rồi chạy `npm start`; auth/chat/socket qua domain pass, không cần loader `tsx` hay source checkout.

### DATA-01 — Xác nhận lượt gửi chỉ sau khi ghi bền vững

- [ ] **Đường mã chưa đạt yêu cầu:** [ChatRepository](../android/feature/chat/src/main/java/com/example/androidmessageapp/chat/data/ChatRepository.java) `sendText` gọi enqueue bất đồng bộ rồi xóa `draft` ngay (khoảng dòng 403–415); `notStored` truyền vào là hàm rỗng. [ChatSurface](../android/feature/chat/src/main/java/com/example/androidmessageapp/chat/view/ChatSurface.java) dòng 549–557 xóa ô nhập ngay, TextWatcher lại lưu draft rỗng. Không có acknowledgment persistence điều khiển UI này.
- Việc làm: chỉ clear editor/reply sau durable enqueue thành công; khi disk full/executor reject giữ nội dung có thể sửa/copy và báo lỗi. Kiểm `retry()` sau lỗi storage không gửi HTTP trước khi command thực sự nằm trên đĩa. Xử lý thứ tự restore/save/send với executor thật, không chỉ `Runnable::run`.
- Đóng khi: kill process trước/giữa/sau enqueue, disk full và executor reject; luôn còn draft hoặc pending đã bền vững, ID không đổi. Test JVM fake API hiện không thay được test kill tiến trình ở các điểm này.

### DATA-02 — Pending khôi phục phải có lối tiếp tục thật

- [ ] [ChatRepository.applyRecovered](../android/feature/chat/src/main/java/com/example/androidmessageapp/chat/data/ChatRepository.java) tạo `Outgoing` nhưng không start request; row có thể là `SENDING` không có request đang chạy. [ChatMessageAdapter](../android/feature/chat/src/main/java/com/example/androidmessageapp/chat/view/ChatMessageAdapter.java) chỉ hiện Retry cho `FAILED`. Unit test hiện tự gọi `conversation.retry(id)`, chưa chứng minh người dùng có nút để thực hiện.
- Việc làm: reconcile pending với server rồi tự retry có giới hạn khi online, hoặc chuyển sang trạng thái chờ/retry có UI rõ. Giữ immutable ID/payload, tôn trọng 429, không replay call signal. Không biến một hàng treo thành một lượt gửi ID mới.
- Đóng khi: airplane mode → gửi → kill → mở lại → online; pending chuyển tới kết quả đúng bằng APK chính mà không gọi method qua test/adb.

### DATA-03 — Sửa trường hợp mất push nhưng ghi đã giao

- [ ] **Đã tái hiện fault probe:** [delivery](../server/src/push/delivery.mjs), đoạn 229–295: query device lỗi bị đổi thành danh sách rỗng; lỗi `access.authorize` bị coi như không quyền; auth/permanent provider lỗi được đưa vào `delivered_targets`. Khi không có cờ retry, job thành `delivered` dù không send thành công.
- Việc làm: phân biệt mất quyền thật với DB/transport lỗi; giữ retry/dead-letter có mã sanitized; cấu hình/auth provider lỗi phải nhìn thấy và có đường khôi phục sau khi sửa credential. Không ghi “delivered” cho một attempt thất bại. Nếu không có thiết bị hợp lệ, ghi outcome skipped riêng với lý do thay vì ngụ ý provider đã giao.
- Đóng khi: inject DB lỗi, FCM 401/403/429/5xx, OAuth lỗi rồi phục hồi; job không mất, device đã thành công không bị resend vì peer lỗi, metric phân biệt queued/provider accepted/skipped/dead. Provider accepted cũng chưa phải thiết bị đã hiển thị.

### SEC-01 — Reset token chưa vượt instrumentation privacy

- [ ] **FAIL thực tế:** [test](../app/src/androidTest/java/com/example/androidmessageapp/shell/ResetTokenPrivacyAndroidTest.java) dòng 26 nhận hint `[passwordAuto]`, dù [IdentityFragment.showSecret](../android/feature/identity/src/main/java/com/example/member3/identity/IdentityFragment.java) có gọi `setAutofillHints(null)` và tắt save. Cần kiểm hành vi nền tảng/API 37 và lifecycle thật, không chỉ nhìn setter.
- Việc làm: bảo đảm field token không được autofill/suggestion/save/retained-input ngoài policy, rồi kiểm recreation/process restore. Nếu framework vẫn báo hint nhưng autofill thực sự bị disable thì sửa test theo thuộc tính bảo mật có ý nghĩa sau khi chứng minh; không xóa assertion để mặc định coi pass. Rà cả screenshot/task/log theo policy.
- Đóng khi: instrumentation mục tiêu và hành trình reset thật pass; token không được giữ/phục hồi trái ý định. Lượt này dừng ở assertion hint, chưa chứng minh toàn bộ Bundle/recreation.

## 5. P1 — Phục hồi, media và quyền phải dùng được trên APK chính

| Trạng thái / ID | Việc phải hoàn thiện và căn cứ | Bằng chứng để đóng |
| --- | --- | --- |
| [ ] **SYNC-01** | Socket refresh chỉ retry tối đa 5 lần rồi `close()`; `ChatRealtime.retrySync()` chỉ chạy khi `online`. `SessionChatSocket` dòng 228–252 và `ChatRealtime` dòng 111 cho thấy banner Retry chưa chắc dựng lại wire đã đóng. `RATE_LIMITED` với deadline tương lai có thể bị coi không retryable vì hỏi `canRetryAt(now)`. | Mất mạng đúng lúc access expiry lâu hơn toàn bộ backoff → bật mạng → phục hồi ≤30s hoặc UI reauth rõ; 429 đợi đủ hạn; hai kỳ expiry liên tiếp, chỉ một socket, không hồi sinh session revoke. |
| [ ] **SYNC-02** | Reconcile cả conversation/poll/member/unread khi COMMIT xong nhưng publish event mất, khi quay foreground và khi bỏ lỡ event dù socket vẫn connected. Cache ngoài trang visible không được giữ reaction/recall/role cũ vô hạn. Xem `ChatRealtime.refreshVisible`, `MessageLedger`, host lifecycle. | Bỏ có chủ đích một event, offline recall tin cũ ngoài trang đầu, remove/add lại rồi mở trong cùng session; mọi view hội tụ, người mất quyền không thấy cache private. |
| [ ] **SYNC-03** | `ChatSurface.publishVisibleRows()` gửi IDs từ adapter search mà không phân biệt chế độ; cần chốt search/pins có được tăng read cursor tích lũy không. Kiểm gap và hai installation cùng account. | Tìm một tin xa không tự báo đã đọc mọi tin ở giữa trái policy; app+bubble và hai máy receipt/unread hội tụ, lúc nghỉ không phát vòng lặp. |
| [ ] **SYNC-04** | Cursor hết hạn/anchor bị xóa hoặc unpin phải có refresh/recovery, giữ draft/selection; retry UI phải đổi trạng thái khi hết Retry-After. | List mở >5 phút rồi More, đổi query, xóa/unpin anchor, 429 date/seconds, 5xx/offline; không lặp cursor hỏng/spinner vô hạn hoặc tạo command ID mới. |
| [ ] **MEDIA-01** | File chưa upload và voice đang ghi/upload chưa là durable command. `ChatSurface.uploadVoice()` xóa file ở cả upload failure; process death có thể mất bản ghi, chỉ attachment ID đã upload mới vào store. | Offline record/chọn file → retry, kill ở trước/sau upload/COMMIT, grant bị thu hồi, file cloud size/MIME thiếu; dữ liệu đã nhận gửi không mất, staging có trần/dọn an toàn. |
| [ ] **MEDIA-02** | VoiceRecorder/MediaPlayer đã có mã nhưng chưa kiểm record/play/seek/audio-focus bằng mic thật; cancel/permission revoke/call interruption, rotation/background và cleanup cần chạy. | Hai APK gửi/nhận AAC từ mic thật, nghe được hai chiều, pause/seek và route đúng, cancel/logout không còn mic/file/job, không tự gửi sau recreate. Public AAC fixture pass chưa đủ. |
| [ ] **MEDIA-03** | Row FILE trong `ChatMessageAdapter.body()` còn là danh sách tên, chưa có photo preview/thumbnail. `ChatMessageFormat.senderTag()` trả prefix UUID cho peer, chưa tên/avatar group. | Ảnh JPEG/PNG có preview/loading/error, xem đúng file và đúng quyền; group ba người thấy tên/avatar phù hợp, reply/forward/reaction/poll có nội dung có nghĩa; không block UI khi decode ảnh lớn. |
| [ ] **MEDIA-04** | Picker/record permission có state gắn surface/request UUID; cần giữ hoặc hủy rõ khi recreate. `ChatSurface` request IDs và host `ProductionChatNavigation` phải cùng lifecycle. | Xoay/theme/process death khi picker/permission/viewer mở; kết quả không gắn nhầm room/account, draft không mất, không upload tự động sau logout. |
| [ ] **CHAT-01** | Pins list và discard đã có, không cần viết lại. Nhưng discard đang ẩn dưới long-press Retry, không có nguyên nhân/copy/edit rõ; terminal predicate không thay quyền xóa lượt gửi uncertain. | Pending validation/file missing/queue full có lỗi dễ hiểu, copy/edit/discard chủ đích; network timeout sau COMMIT phải reconcile, không làm hai tin. TalkBack truy cập được action. |
| [ ] **CHAT-02** | Cache hiện có giới hạn theo conversation nhưng phải đo tổng account, file bytes, draft write queue, socket/listener/timer và cleanup. Cache model không giữ đủ mọi semantic message (poll/reply/revision/reaction). | 100 vòng mở/đóng/xoay/chat+bubble/account switch, history dài; cache có trần toàn cục, không xóa pending chưa bền; dữ liệu sau resync không sống lại recall hoặc giả poll thành text. |
| [ ] **IDENTITY-01** | Logout chung đã sửa nhưng vẫn cần test disk clear fail, cleanup listener throw, logout offline, login user B khi clear A còn chạy; HTTP/socket/upload callback cũ phải bị fence. Kiểm restore Keystore/Room migration/backup policy. | Tất cả entrypoint logout cùng policy; memory fence ngay, disk ngoài main, không restore credential cũ sau restart; A không xóa credential/cache B; Android backup/device transfer không mang token/chat private. |
| [ ] **FEATURE-01** | Nghiệm thu identity/social/conversations/group/poll bằng UI production, không suy ra từ 62 API hoặc fixture demo. | Ba account OWNER/ADMIN/MEMBER: request/accept/block; direct không trùng; group add/remove/transfer/leave/add lại; poll vote/change/close đồng thời; quyền, list/unread và lỗi đều hội tụ qua domain. |
| [ ] **FEATURE-02** | Typing/presence có event nhưng chat UI chưa được chứng minh hiển thị đầy đủ; trạng thái loading/empty/offline/denied/retry phải đúng từng màn. | Peer typing có expiry/privacy, account switch không còn peer cũ; lỗi phòng khác lỗi phiên; Back/cold-start không mở protected view trước restore. |

## 6. P1 — Provider thật, không dùng stub để đóng mục

| Trạng thái / ID | Việc cần làm trên host và app | Đóng khi |
| --- | --- | --- |
| [ ] **PUSH-01** | Tạo/chọn Firebase project cùng applicationId; cấp build `appPushProvider=fcm` + bốn FirebaseOptions; server `PUSH_PROVIDER=fcm`, project và OAuth provider module. Mặc định cả app/server hiện disabled; startup “configured” không là delivery. [Gradle](../app/build.gradle.kts), [provider](../server/src/push/provider.ts). | Token FCM thật đăng ký đúng installation/session; foreground/background/cold start/Doze/lockscreen và token rotation/reinstall/account switch pass. Không tạo giả service account để gọi là FCM thật. |
| [ ] **PUSH-02** | `firebaseSender` chỉ gửi token+data, chưa có Android priority/TTL theo message/call. Call push vẫn inline, khác message outbox; 45s ringing không chịu được hàng dài timeout provider. [delivery](../server/src/push/delivery.mjs), [call service](../server/src/domain/calls). | Call incoming/ended có TTL/expiry/fresh state; provider chậm không giữ API quá read timeout; cold start fetch call trước báo, mute/permission/privacy/dedup đúng. |
| [ ] **PUSH-03** | Lease outbox 30s claim cả batch rồi xử lý tuần tự; nhiều device/provider timeout có thể vượt lease, chưa có owner fencing/renew khi finalize. Có nguy cơ attempt cũ ghi đè attempt mới khi drain/restart/worker trùng. | Fake clock/provider >lease, hai worker hoặc drain đồng thời, kill sau send trước ACK; không mất job/progress và có dedup chấp nhận at-least-once; không hứa exactly-once FCM. |
| [ ] **MAIL-01** | Cấp adapter reset thật ngoài repo, SMTP/API và sender/domain; chọn mã nhập màn hiện có hoặc hoàn thiện landing/app link nếu dùng link. `RESET_DELIVERY_MODULE` chưa có proof triển khai. | Hộp thư thật nhận mã tiếng Việt; request email tồn tại/không tồn tại trung tính; sai/hết hạn/one-use, password mới và revoke session/call đúng. Không lấy token từ DB/log thay email. |
| [ ] **MAIL-02** | Reset delivery hiện `tx.afterCommit(() => delivery.send(...))`, chưa durable retry/outbox; callback vẫn được await, provider không resolve có thể giữ HTTP dù DB đã commit. [identity service](../server/src/domain/identity/service.ts:77), [transactions](../server/src/foundation/db.ts). | Provider timeout/quota/down và restart không mất email đã nhận job; bounded deadline/retry/expiry/dedup, secret/token không log; response không tiết lộ existence/delivery. |
| [ ] **CALL-01** | Deploy coturn phù hợp **PC host**: public IP/port-forward/firewall nếu khả thi, hoặc TURN ngoài host nếu mạng CGNAT. Tunnel HTTP không chở TURN UDP. Đồng bộ TURN_URLS/SECRET/TTL, credential ngắn hạn. | Hai điện thoại trên hai mạng ép RELAY; selected pair xác nhận relay, audio/video hai chiều, UDP và TCP fallback, vượt expiry credential. Local Docker TURN packet smoke trước đây chưa đáp ứng. |
| [ ] **CALL-02** | Kiểm đầy đủ state/lifecycle WebRTC và notification thật: busy/reject/missed/timeouts/end race, selected session, deny/revoke mic/camera, audio focus/Bluetooth, background/rotate/task removal/network change. | ≥20 call ngắn + một call ≥30 phút, hai phía history/duration/reason đúng; ENDED không sống lại, logout/remove/block dọn mic/camera/renderer/factory/timer. |

## 7. Vận hành lâu dài và an toàn trên PC này

| Trạng thái / ID | Việc cần làm | Đóng khi |
| --- | --- | --- |
| [ ] **OPS-01 — P0** | Hoàn thiện volume PostgreSQL bền, giới hạn disk và backup **ngoài host/ổ chính**, ít nhất mỗi ngày/giữ 7 bản, mã hóa/quyền truy cập. Có script backup/restore local không đồng nghĩa đã vận hành backup. | Restore vào DB riêng gồm text/file bytes/schema, kiểm count/hash/role/outbox/session; RPO ≤24h, RTO ≤60 phút có số đo; người khác làm theo runbook được. |
| [ ] **OPS-02 — P1** | Chốt uptime/điện/mạng/Docker Desktop autostart và cập nhật Windows. Hiện sleep AC=0, DC=0x384 (~15 phút); không tự sửa power policy trong audit. Cloudflared Auto đã có, còn DB/backend recovery. | Cold boot/logon/logout, mất mạng/reconnect, nguồn điện theo cách sử dụng thực; server tự lên mà không cần terminal, có người phụ trách host/domain/cert. |
| [ ] **OPS-03 — P1** | Giám sát từ ngoài host cho HTTPS/ready, DB/disk, 5xx, queue pending-age/dead-letter, FCM/mail/call sweep, crash/ANR có consent. Có retention/log rotation/budget disk. | Gây một lỗi staging có kiểm soát, cảnh báo đến người xử lý ≤5 phút; request/job IDs đủ debug nhưng không text/email/token/SDP/secret. |
| [ ] **OPS-04 — P1** | Retention có test fail trên working tree: thêm sweep stale device làm số session bị xóa 3 thay vì 2. Chốt policy token/session rồi cập nhật implementation/test đồng nhất. Kiểm race cleanup attachment với assign avatar/forward và lock/FK thực tế, không chỉ snapshot NOT EXISTS. | Suite maintenance unit+PostgreSQL pass; concurrent assign/forward không để avatar/file dangling hoặc xóa dữ liệu còn dùng; sweep bounded/non-overlap/close; đưa suite vào gate mặc định. |
| [ ] **OPS-05 — P1** | Sửa gate PostgreSQL có thể treo, thêm deadline từng suite/test và cleanup owned DB/process khi fail; gate không được pass nhờ skip. Lượt này 2 lần runner parallel không kết thúc, sequential 31 messaging pass. | Lệnh tài liệu `check:postgres` hoàn tất lặp lại trên checkout sạch, không cần kill tay; server/PG connections/socket/timer hết sau test, report rõ fail/cancel/timeout. |
| [ ] **SEC-02 — P1** | Messaging npm audit báo `engine.io-client` và nested `ws` high, cùng [GHSA-37g9-w4hg-h9qr](https://github.com/advisories/GHSA-37g9-w4hg-h9qr), ws range `>=8 <8.23.0`. Cần phân loại dev/runtime và dependency tree thật của image, cập nhật lock tối thiểu phù hợp, không upgrade hàng loạt. | Audit production artifact giảm đúng advisory hoặc có phân tích reachability có bằng chứng; HTTP/socket/load và lock reproducibility pass sau sửa. Lượt này chưa tái hiện khai thác. |
| [ ] **SEC-03 — P1** | Rà secret tracked/history/artifact và merged release manifest, backup rule/FileProvider/URI grants/intent route, IDOR đủ domain, proxy trust/rate limits/body/upload 10MiB toàn tuyến. Test public hiện chỉ chứng minh outsider conversation/file smoke. | Account ngoài quyền không đọc/ghi protected resources; forged XFF không chọn rate bucket, upload limit/lỗi rõ, release không fixture/trust-all/debug CA/token/keystore; log provider/DB lỗi sanitized. |
| [ ] **SEC-04 — P1** | File local `run-command.md` có gán `CODEX_API_KEY`; đã xác minh file ignored và không tracked, không chép giá trị vào báo cáo. Chuyển credential khỏi ghi chú cạnh repo sang nguồn secret của launcher; rà history/artifact trước khi chia sẻ bản source có cả file local. | Bộ bàn giao không mang credential; nếu phát hiện đã lộ qua log/lịch sử/chia sẻ thì rotate đúng key. Việc có key local không tự chứng minh đã bị người ngoài lấy. |
| [ ] **PERF-01 — P1** | Load smoke đã pass nhưng cần ≥30 phút trên cấu hình nghiệm thu và đo qua tunnel; tránh dùng local latency để cam kết Internet. Thêm dataset thực text/photo/file/voice và 1.000 logical send qua fault/restart. | 10 user/20 socket/10k tin, API p95 ≤2s, peer render p95 ≤3s, server lỗi <1%, không 429 từ proxy IP sai; đúng một kết quả/logical send hoặc lỗi cuối rõ. |
| [ ] **PERF-02 — P1** | Soak server/worker 24h, hai máy dùng thật ≥2h; đo resource sau nghỉ, backlog/provider lỗi/disk tăng và phục hồi. | Không crash/ANR/hang/leak capture; queue có tiến triển/cảnh báo, socket/thread/FD về nền, cache có trần. Không đòi RAM byte-for-byte bằng trước. |

## 8. Artifact giao và kiểm cuối

- [ ] **REL-01 — P1:** cấu hình signing release bằng key phát hành bền ngoài Git, có backup an toàn; app hiện chưa có `signingConfigs` production. Key TEST và APK test cũ không thay bản giao. Build domain production + FCM đúng project, verify signature/hash/version; cài sạch và **nâng cấp** bản đang giữ data không mất session/cache/pending trái policy. R8/JNI/WebRTC/Firebase/Room phải chạy, không chỉ assemble pass.
- [ ] **REL-02 — P1:** chạy APK chính qua **public domain** trên hai điện thoại thật/hai mạng, thêm hai installation cùng account; ma trận login/reset/social/group/poll/text/photo/file/voice/search/pins/retry/bubble/push/audio-video call. Ghi expected/actual, APK hash, backend commit/image, schema, OS/mạng và thời điểm. Main harness localhost và Node public smoke là hai bằng chứng bổ trợ, chưa ghép thành acceptance này.
- [ ] **REL-03 — P1:** kiểm minSdk30 và phiên bản thiết bị hiện hành, small/landscape/font200%/IME/dark/light/TalkBack; mọi màn có loading/empty/error/retry/cancel; action không chỉ long-press kín; không hardcode UUID làm tên người dùng hay hướng dẫn người dùng đọc README để sửa lỗi host.
- [ ] **REL-04 — P1:** remote CI của commit giao gồm Android/backend/contracts và main-APK gate không skip; clean checkout build/run theo JDK/SDK/Node đã chốt. Nếu cần hồ sơ đồ án: báo cáo Word, ảnh APK chính, source/backend/API/ERD/runbook/APK, giới hạn trung thực; deadline/rubric lấy từ LMS thật. Đây không phải hạng mục thêm tính năng ngoài phạm vi.
- [ ] **REL-05 — P1:** đồng bộ tài liệu tiến độ. Checklist cũ còn mô tả lịch sử “RAM-only/voice chưa có/outbox chưa có” dù đã có implementation; có checkbox local đang thay đổi chưa commit. Viết hiện trạng và phần còn thiếu riêng, giữ evidence commit. Không dùng ô X của test nhỏ để tuyên bố toàn bộ online/release đã xong.

## 9. Thứ tự triển khai và điểm kết thúc

1. **HOST-01–03, OPS-01:** chốt DB thật/secret/volume, deploy backend ổn định ở 3101, cold boot và backup/restore; không để domain chỉ sống khi có phiên test.
2. **DATA-01–03, SEC-01, SYNC-01 và OPS-04–05:** sửa các lỗi persistence/recovery/delivery và test fail/treo đã chỉ ra; regression phải chạy trong gate bình thường.
3. **MEDIA/CHAT/IDENTITY/FEATURE:** hoàn thiện các lỗ hổng production UI/lifecycle và kiểm kill/permission/revoke trên APK thật.
4. **PUSH/MAIL/CALL:** cấu hình provider thật, không dùng credential giả, no-op sender hay TURN bridge local để đóng nghiệm thu.
5. **PERF/SEC/REL:** ký artifact, remote CI/clean install/upgrade, kiểm hai mạng, load/soak và bàn giao runbook.

**Chỉ gọi là hoàn thiện khi** APK release được giao dùng qua domain bằng thao tác bình thường; host tự phục hồi; text/photo/voice/social/group/poll/push/call/reset đã có hành trình pass; dữ liệu không mất/trùng/sai quyền ở fault matrix; provider thật và backup/restore/load/soak đủ bằng chứng. Không cần thêm replica, event bus, cloud khác hoặc tính năng mới nếu một host hiện tại đáp ứng các điều kiện này.

## 10. Lệnh tái kiểm và giới hạn còn mở

Từ `server/`, cấp `TEST_DATABASE_URL` qua secret/local env tới **DB admin test có tên guard cho phép**, không trỏ production. Chọn `ANDROID_SERIAL=emulator-5580` chỉ khi đó vẫn là AVD riêng, JDK/SDK/OpenSSL đúng trước khi harness có quyền cài/clear app.

```powershell
npm run check:offline
npm run check:postgres
node scripts/run-tests.mjs tests/maintenance/*.test.ts
npm run test:android:main
# Sau khi cài APK + test APK mới trên AVD riêng:
adb -s emulator-5580 shell am instrument -w -r -e class com.example.androidmessageapp.shell.ResetTokenPrivacyAndroidTest com.example.androidmessageapp.test/androidx.test.runner.AndroidJUnitRunner
# Từ repo root:
.\gradlew.bat testDebugUnitTest :app:assembleRelease --max-workers=2 --console=plain
```

Lượt này **chưa có** nghiệm thu hai điện thoại/hai mạng, FCM/email/TURN Internet thật, upgrade bản giao, cold boot host, backup ngoài host, full 30 phút/24h hoặc remote CI. Sau khi origin audit dừng, kiểm public health lại trả **502**. Các giới hạn này là việc cần hoàn tất, không được đổi thành N/A chỉ vì chưa có thiết bị/credential.
