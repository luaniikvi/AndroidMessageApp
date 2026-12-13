# Tiến độ hoàn thiện — ledger bằng chứng

Cập nhật: **12/12/2026**, Asia/Bangkok. Snapshot mã nguồn: `0879328` cộng thay đổi local hiện có. Đây là ledger minh bạch cho [checklist](../PROJECT_COMPLETION_CHECKLIST.md), trạng thái đã được đồng bộ trực tiếp vào checklist bằng `[ ]` / `[/]` / `[X]`; ledger này **không** phải hồ sơ nghiệm thu release.

## Phạm vi wave này

- Đã xử lý tài liệu QA-07/QA-08 trong các path được sở hữu: đánh dấu snapshot lịch sử/demo, sửa mô tả N2 còn nói Room chưa ghép và token `alice`/`bob`, thay link `README_N4.md` bằng tài liệu hiện có, cập nhật ghi chú heartbeat cũ ở tài liệu N1.
- Không khôi phục `README_N4.md`. Trong wave tài liệu ban đầu không sửa root README/ARCHITECTURE/checklist/contracts; checklist đã được cập nhật trạng thái riêng theo yêu cầu sau đó. Không chạy Gradle, không test DB/provider thật, không commit/push.
- Các kết quả local trong tài liệu cũ chỉ là **bằng chứng sẵn có**, không tự động trở thành acceptance hiện tại.

## Kết quả đã kiểm và push trên integration

Các commit dưới đây đã được review và push riêng từng bước. Đây là tiến độ triển khai, chưa phải acceptance của toàn bộ checklist.

| Commit | Thay đổi | Bằng chứng đã chạy |
|---|---|---|
| `1e64ba1` | Baseline môi trường test riêng | [Báo cáo baseline](LOCAL_BASELINE_2026-12-12.md): offline/PostgreSQL, 354 JVM tests, APK main qua HTTPS local và process-death restore |
| `e350a05` | Tài liệu lịch sử và liên kết | Quét relative Markdown links pass |
| `33e8d8b` | Fence session dù persistence/cleanup lỗi | Network/identity/device JVM pass; disk logout ngoài main còn phải hoàn thiện |
| `4389f65` | Lỗi action không tự xóa room hợp lệ | Chat JVM pass; giữ fence room bị revoke, chưa tự mở lại trước reauthorization |
| `6585b85` | Picker đúng MIME, xử lý viewer/file thiếu, sender/time/reaction | Chat/app JVM pass; viewer thật và tên người gửi group còn giới hạn |
| `2e96828` | Relay-only debug và selected-pair stats | Calls JVM 6 tests pass; candidate nominated đơn lẻ không chứng minh relay; chưa test TURN Internet |
| `3527ab0` | Proxy trust hẹp, DB/shutdown deadline | Offline và PostgreSQL gates pass, gồm 21 server tests; DB timeout thực tế tiếp tục được kiểm riêng |
| `56bd2f0` | Chặn release endpoint sai | Default domain pass; rỗng/localhost release fail đúng gate; debug localhost pass |
| `f70cefc` | Session check trong transaction messaging, chuẩn hóa 429 | Offline/PostgreSQL messaging regressions pass; race với auth thật tiếp tục được kiểm riêng |
| `01f4f02`, `ad9de0c` | Backend nhận CHAT FILE AAC theo content | 3 voice tests pass, có AAC tone giải mã được; Android record/playback đang triển khai |
| `d4c9f83` | Log messaging/realtime/after-commit chỉ mã cố định | 5 focused tests pass; chưa phải audit toàn bộ secret/history |
| `75fd326` | Receipt chỉ announce khi cursor thực sự tăng | 5 tests pass trên PostgreSQL, gồm lặp/đi lùi/read và tách user; phần coalescing Android đang làm |
| `cd3717d` | Sửa compile `FileOfflineChatStore`, lint/typecheck load harness | `check:offline` PASS sau khi sửa (`npm run lint`, `typecheck`, `build`) |
| `f1a2ddc` | Push outbox bền vững trong transaction + worker lease/retry/dead-letter | `durable-push.test.mjs` 8 test pass (rollback, restart, lease reclaim, exhaustion/expiry, revoked, enqueue không chờ provider, HTTP qua worker) |
| `fbf5d4b` | `RetentionWorker` + hook `startRuntime` | `retention.unit.test.ts` 2 pass; integration test có trong repo, sweep trên DB staging còn mở |
| `4f8fa1e` | Hợp nhất logout fencing + reset-token privacy | `NetworkAdaptersTest` 19, `SessionStoreTest` 12, identity/device JVM pass; `ResetTokenPrivacyAndroidTest` chưa chạy trên AVD |
| `5d98684` | Socket reauth backoff, rejoin sau remove→add, store abstraction | `SessionChatSocketTest` 18, `SocketIoConnectionTest` 14, `ChatRealtimeTest` 53, `FileOfflineChatStoreTest` 13 pass |
| `5c7d207` | Nối voice UI + `rejoin` vào surface, chuỗi chat | `VoiceRecordingRulesTest` 3, `ChatRepositoryTest` 29 pass |
| `450c280`, `add34ca` | Voice MIME allowlist, cache attachment metadata | `AttachmentSecurityTest` 8, `FileOfflineChatStoreTest` 13 pass |
| `84dd6a0` | Persist draft/pending/history vào production chart + `discard()` | `ChatOfflinePersistenceTest` 4 test pass (process death, retry identity, account isolation, revoke drop); `:app:compileDebugJavaWithJavac` PASS |
| `5570662` | Test integration chờ push outbox thay vì inline | `check:postgres` PASS: 8 smoke + 3 migration + 31 messaging-PG + 26 server |
| `5494c50` | Ghi tiến độ đã kiểm vào checklist/ledger | Docs-only; các gate ở trên đã chạy trước khi ghi |
| `22893db` | Danh sách tin ghim (`pins`) + `discard` pending lỗi | `ChatRepositoryTest` 30 pass (pin ngoài trang, lỗi pin không fence room); `ChatOfflinePersistenceTest` 4 pass |
| `60b0123` | Banner mất kết nối + retry đồng bộ trong chat | `ChatRealtimeTest` 53, `ChatSurfaceSessionTest`, chat 246 test pass |
| `178ca8d` | Refactor `:app` sang MVVM (staged từ phiên trước) | `:app:assembleDebug` + `:app:testDebugUnitTest` PASS (4 suite MVVM mới) |
| `8476f93` | `RetentionWorker` quét device token stale trước session | `retention.integration.test.ts` 4/4 pass trên PostgreSQL thật (thêm ca stale/live token) |
| `72f34d7` | Boot fail-fast: in nguyên nhân đã redact, `exit(1)` | `runtime.unit.test.ts` 7/7 pass (thêm ca redact + force-exit); `check:offline` EXIT 0 |
| `6299d6b` | Script ops start/stop + ignore `ops/prod.env`, log, PID | Backend lên bằng script, `/health` + `/ready` 200 local |
| `b748195` | Smoke realtime public qua tunnel | `PEER RECEIVED via public WebSocket: Realtime qua tunnel seq 1 / SMOKE PASS` |
| — | Gate tổng cuối lượt | `check:offline` PASS; `check:postgres` PASS; Android 42 suite / 409 test / 0 failure; `assembleDebug` + `assembleRelease` PASS |
| — | Triển khai online 12/12 tối | [Bằng chứng](ONLINE_DEPLOYMENT_2026-12-12.md): áp `M_0004` lên DB triển khai (10 migration), `/health` 200, `/ready` 200, me 401, Socket.IO polling 200 + namespace auth, APK release ký TEST cài sạch AVD mở launcher |
| `48c477c` | `ops/api-matrix.cjs` — ma trận 62 API + IDOR | **69/69 PASS** qua domain thật (4 tài khoản): refresh rotate, mật khẩu cũ/token revoked bị chối, chéo quyền conv/group/recall/attachment/ice-config 403-404, poll GROUP + vote sau close bị chối |
| `cffc5dd` | Runbook + autostart | `docs/qa/RUNBOOK.md`; shortcut Startup chạy được (task scheduler cần admin) |
| `2c713ff` | `ops/limits-probe.cjs` — NET-11/SEC-05 | **5/5 PASS**: JSON 1.3 MiB→413, upload 11 MiB→413, unknown field→422, UUID sai→422, burst→429 JSON |
| `9d5cd0e` | `ops/soak.cjs` — đo tài nguyên | smoke 4 phút PASS; sau đó **soak 15 phút PASS**: RSS 39→46 MB, handle 262 ổn định, 0 lỗi / 150 send + 150 read |
| `135c029` | Role DB least-privilege (SRV-05) | `messaging_app` NOSUPERUSER/NOCREATEDB chỉ DML; runtime chuyển role, health/ready/realtime-smoke pass |
| `c257701`, `d753b93` | Hồ sơ soak/role/QA-01, đánh dấu trung thực | OPS-01 `[X]`, OPS-02 `[/]`, DONE-06 `[/]`; QA-01 giữ `[/]` (instrumentation treo trên emulator, không có kết quả mới) |
| `cf04c94` | SEC-06 — kiểm manifest release bằng `aapt2` | 7 activity, chỉ `ShellActivity` exported; FileProvider không export + grantUriPermissions; `FirebaseInstanceIdReceiver` bảo vệ bằng permission Google; không `debuggable`; demo/fixture debug không vào release |
| `ebe17b0` | FCM token provider + Mailjet adapter | `ops/fcm-token-provider.mjs` (JWT RS256 + cache), `ops/reset-delivery.mjs` (SMTP STARTTLS, không lộ secret); `provider-modules.unit.test.ts` **7/7**; probe thật tới Mailjet `SMTP rejected password` (thiếu API key) |
| `fb285f0` | TURN relay + kiểm chứng thật | coturn Docker (`infra/turn.compose.yml`); `ops/turn-check.mjs` + `ops/provider-check.mjs`: server cấp credential, relay thật `allocate ok lifetime=600s relayed=true`; `ops/env-audit.mjs` SRV-01/02 pass |
| `0bce5cd` | REL-02 version 2/1.1 + báo cáo Markdown | `docs/BAO_CAO_DO_AN.md` thay `.docx`; build release JDK 25 PASS, `FCM_ENABLED=true`, `versionCode=2` |
| `25fce02` | Giám sát + bằng chứng tải | `docs/qa/MONITORING.md` (UptimeRobot free); `docs/qa/LOAD_RESULT_2026-12-12.md` smoke 5 phút: apiP95 177ms, peerP95 49ms, 0 lỗi |
| `4122510` | Probe realtime idle/restart | `ops/realtime-soak.mjs` (90s idle, 0 disconnect); `ops/reconnect-check.mjs` (restart thật, phục hồi 4s, subscribe lại, tin sau restart tới peer) |
| `9bbe8a5` | SEC-08 — vá `ws` DoS | override `ws@^8.23.2` cho cả hai package; `npm audit` 0 lỗ hổng; 15/15 + 31/31 test pass |
| `4a0763d` | QA-06 + UI-05 | build/unit test với JDK 25 PASS; lint 0 error, 26 warning (tất cả luồng thật nằm ở `src/debug`) |
| `a00984b` | **Sửa crash production** + OPS-06 | `pg.Pool` thiếu listener `'error'` → DB chớp tắt làm sập API; đã vá, `fault-drill` 6/6 |
| `7743394` | OPS-03 — backup/restore đo được | dump 178 KB, restore 1.8s, **RTO 0.05 phút**, checksum 5 bảng khớp |
| `1c62417`, `a430455` | Harness refresh token | 30 phút outlives access token 15 phút; refresh ở mọi request như client thật |
| `41dd357` | OPS-08 — release manifest | `ops/release-manifest.mjs` phát hiện APK ký cũ **trước HEAD** và trả exit 1 |
| `3a1cca4` | OPS-05 — provider lỗi nhìn thấy | log trạng thái TURN/reset khi boot; `provider-failure-check.mjs` 6/6 |
| `12376a4` | DONE-04 — 20 chu kỳ phục hồi | 20/20 reconnect 0.2–0.5s, dữ liệu ghi lúc đứt vẫn đọc được |
| `c711695` | Runbook provider | mục 7–10: TURN/mail/FCM, probe sức chịu đựng, sự cố đã chữa |

Image `android-message-runtime:completion-20261212` được build từ source đến `d4c9f83`. Test Docker default CMD pass: auth, gửi tin, nhận Socket.IO và SIGTERM exit 0. Image cần build lại nếu source runtime thay đổi.

Release build tại source Android `2e96828` + endpoint gate `56bd2f0`: assembleRelease, bundleRelease và lintRelease pass (0 error, 29 warning, 3 hint). APK ký bằng khóa TEST RSA 3072 ngoài Git đã verify v3, cài sạch và mở launcher trên AVD riêng. SHA-256 APK TEST: `B851BB2E7C51D1FC6601302155E5EF114B3B15D2FB662705D584C128CF445B8B`. Chưa test nâng cấp hoặc luồng login release qua domain. AVD từng hiện ANR của System UI; sau chọn Wait launcher hiển thị, crash buffer app rỗng. Kết quả này không chứng minh app không ANR trên phần cứng thật. Cần build và kiểm lại sau các thay đổi Android tiếp theo.

Môi trường được tạo riêng: PostgreSQL 17, AVD API 37 `emulator-5580`, keystore TEST ngoài tracked source. Không dùng dữ liệu thật để seed/reset. Kiểm HTTPS public trả **502** ở health/ready/me; baseline domain cũ không chứng minh deployment đang hoạt động. Chưa có credential provider thật hoặc hai điện thoại thật.

Các phiên tiếp theo đang xử lý socket expiry/retry, logout/reset token, receipt monotonic/coalescing, push failure isolation, reauthorization room, voice Android, race PostgreSQL và backup/restore local. Không suy ra pass từ việc phiên đã khởi chạy.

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
