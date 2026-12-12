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

Migration trên DB triển khai (`chianv-n1-postgres-1`, `chianv_n1_dev`) sau khi áp:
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

- `ops/start-server.ps1 [-Background]` đọc `ops/prod.env` (không tracked) rồi chạy
  `node dist/server/src/bootstrap/main.js`.
- `ops/stop-server.ps1` dừng theo PID file.
- `ops/prod.env` và log/PID bị `.gitignore` chặn; secret không nằm trong repo.

## 6. Còn mở (không over-claim)

Các mục dưới **chưa** được chứng minh bởi lượt này và vẫn giữ `[ ]`/`[/]`
trong checklist:

- Hai điện thoại thật trên Wi-Fi + 4G/5G; login release qua domain trên thiết bị.
- FCM thật, email reset thật, TURN/coturn public IP, media hai mạng.
- Backup ngoài host + RPO/RTO đo được; soak 24 giờ; load 30 phút.
- Auto-start sau reboot, giám sát/cảnh báo ngoài host.
