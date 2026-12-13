# Online deployment evidence — luaniikvi.online

Ngày chạy: **12/12/2026** (Asia/Bangkok), nhánh `integration`. Đây là bằng chứng
triển khai thật qua tunnel, không phải kết quả test cục bộ. Phạm vi: mở khoá
502 của tunnel và chứng minh HTTP + realtime + APK release hoạt động qua
`https://luaniikvi.online`.

## 1. Nguyên nhân 502 và cách xử lý

| Triệu chứng | Nguyên nhân đã xác định | Sửa |
| --- | --- | --- |
| `/health` public trả 502, `127.0.0.1:3101` không có listener | Backend không chạy; DB dev thiếu migration `M_0004_push_outbox` nên boot thất bại | Áp migration + khởi động backend bằng `ops/start-server.ps1` |
| Boot thất bại nhưng không rõ nguyên nhân | `runBackend()` nuốt exception (`catch {}`), chỉ in một dòng chung | `72f34d7`: in lỗi đã redact `postgres://` và `process.exit(1)` |
| Process có thể treo giữ holder socket | Chỉ set `process.exitCode` mà không exit | `72f34d7`: fail-fast + regression `runtime.unit.test.ts` |

Migration trên DB triển khai (`android-app-server-postgres`, `messaging_dev`) sau khi áp:
`D_0001…D_0006` và `M_0001…M_0004` = **10 migration**, checksum verified.

## 2. Kiểm chứng HTTP qua public domain

```text
GET https://luaniikvi.online/health  -> 200 {"data":{"status":"ok","milestone":4}}
GET https://luaniikvi.online/ready   -> 200 {"data":{"database":"connected"}}
GET https://luaniikvi.online/api/v1/me (không token) -> 401
GET https://luaniikvi.online/socket.io/?EIO=4&transport=polling -> 200, upgrades=["websocket"]
```

Luồng ghi thật qua tunnel (tài khoản thử `*.@luaniikvi.test`, dữ liệu test):
`POST /auth/register` 201 → `POST /auth/login` 200 → `GET /me` 200 →
`POST /conversations/direct` 200 → `POST /conversations/{id}/messages` 201
(`seq=2`) → `GET /conversations/{id}/messages?limit=10` 200.

## 3. Kiểm chứng realtime qua tunnel

`ops/realtime-smoke.cjs` (dùng `socket.io-client` có sẵn của server, không thêm
dependency):

```text
conversation 8005f774-8b58-4d73-81b0-b365ccafa4ba
sockets connected Xdyp8yc1B5SFZGdNAAAE nWrgXOHFjhnfYYrnAAAF
B subscribed
HTTP sent seq 1
PEER RECEIVED via public WebSocket: Realtime qua tunnel seq 1
SMOKE PASS
```

Chứng minh: handshake namespace `/v1` với `auth.accessToken`, `conversation.subscribe`
được ACK, gửi HTTP thì peer nhận `message.created` qua WebSocket — toàn tuyến
polling → upgrade → namespace auth → emit đều qua tunnel public.

## 4. APK release qua domain

- `:app:assembleRelease` PASS với endpoint mặc định `https://luaniikvi.online/api/v1/`
  (gate `56bd2f0` vẫn chặn rỗng/localhost).
- Ký bằng keystore TEST ngoài Git (`apksigner verify` v3, RSA 3072,
  `CN=AndroidMessageApp Test`).
- SHA-256 APK: `7A1162B61DE92C65A47931ED2D37D38BCA0A7FA1117C9C29DE0FBE1D45B40A66`.
- Cài sạch (`uninstall` → `install`) trên AVD `emulator-5580cd`: Success.
- Mở launcher: `topResumedActivity=…/.shell.ShellActivity`, `Displayed … +2s459ms`,
  logcat không có `AndroidRuntime`/FATAL; nút **Đăng nhập** hiển thị đúng.

## 5. Vận hành

- `ops/start-server.ps1 [-Background]` đọc `ops/.env` (không tracked) rồi chạy
  `node dist/server/src/bootstrap/main.js`.
- `ops/stop-server.ps1` dừng theo PID file.
- `ops/.env` và log/PID bị `.gitignore` chặn; secret không nằm trong repo.

## 6. Còn mở (không over-claim)

Các mục dưới **chưa** được chứng minh bởi lượt này và vẫn giữ `[ ]`/`[/]`
trong checklist:

- Hai điện thoại thật trên Wi-Fi + 4G/5G; login release qua domain trên thiết bị.
- FCM thật, email reset thật, TURN/coturn public IP, media hai mạng.
- Backup ngoài host + RPO/RTO đo được; soak 24 giờ; load 30 phút.
- Auto-start sau reboot, giám sát/cảnh báo ngoài host.

## 7. Soak ngắn 15 phút (bằng chứng DONE-06 một phần)

`ops/soak.cjs` với `SOAK_MINUTES=15`, `API_BASE=http://127.0.0.1:3101` (đo server thật, không qua
Cloudflare để tránh nhiễu mạng):

| Phút | sends | reads | errors | RSS | handles |
| --- | --- | --- | --- | --- | --- |
| 0 | 10 | 10 | 0 | 39 MB | 263 |
| 3 | 40 | 40 | 0 | 42 MB | 262 |
| 6 | 70 | 70 | 0 | 44 MB | 262 |
| 9 | 100 | 100 | 0 | 46 MB | 262 |
| 11 | 120 | 120 | 0 | 45 MB | 263 |
| 15 | 150 | 150 | 0 | ~46 MB | ~262 |

**PASS**: RSS tăng 7 MB/15 phút (ngưỡng 120 MB), handle không tăng, 0 lỗi trên 150 lượt gửi +
150 lượt đọc. Giới hạn: một tiến trình, một máy, 15 phút — **không** phải soak 24 giờ `DONE-06`;
chưa có hai điện thoại thật, FCM/TURN thật, 100 vòng chat hay 20 cuộc gọi.

## 8. Role database least-privilege (SRV-05)

Runtime ban đầu dùng `messaging_owner` (superuser + createdb). Đã tạo role riêng **`messaging_app`**:
`LOGIN`, `NOSUPERUSER`, `NOCREATEDB`, `NOCREATEROLE`, chỉ `SELECT/INSERT/UPDATE/DELETE` trên
`domain`/`messaging`/`public` + `USAGE/SELECT` sequence + `EXECUTE` function, kèm default
privileges. Chuyển `ops/.env` sang role này, restart server: `/health` ok, `/ready` connected,
`ops/realtime-smoke.cjs` **SMOKE PASS**, `ops/api-matrix.cjs` 69/69. Migration/backup vẫn dùng
role owner.

## 9. QA-01 (instrumentation APK chính) — trạng thái trung thực

`npm run test:android:main` chạy tới `assembleDebugAndroidTest` **BUILD SUCCESSFUL** nhưng không
hoàn tất instrumentation trong lượt này: lần đầu vướng xung đột chữ ký trên `emulator-5580` (đang
cài bản release TEST), lần sau `am instrument` trên `emulator-5554` treo (emulator không phản hồi,
phải `adb kill-server`). Đây là hạn chế emulator của máy, không phải kết quả test; bằng chứng
instrumentation cũ (11/12) không tính cho mã hiện tại. QA-01 giữ `[/]`.

Chạy lại trên AVD sạch:

```powershell
cd server
$env:TEST_DATABASE_URL = (Get-Content -Raw ..\.git\codex-orchestrator\test-database.url).Trim()
$env:ANDROID_SERIAL = 'emulator-5554'
npm run test:android:main
```

