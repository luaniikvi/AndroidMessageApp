# Runbook triển khai — PC + cloudflared → luaniikvi.online

Cập nhật: **12/12/2026**. Phạm vi: một máy Windows chạy backend + connector, DB PostgreSQL trong
Docker. Đây là hồ sơ tái lập cho `OPS-01`/`NET-09`; các mục đo backup/soak/monitor vẫn mở.

## 1. Thành phần và vị trí

| Thành phần | Vị trí | Ghi chú |
| --- | --- | --- |
| Backend (N1+N2 tích hợp) | `F:\AndroidStudioProjects\AndroidMessageApp\server` | artifact `dist/server/src/bootstrap/main.js` |
| PostgreSQL 17 | Docker container `android-app-server-postgres` | `127.0.0.1:54311`, DB `messaging_dev` |
| Connector | `cloudflared` chạy cùng máy | ingress `http://localhost:3101` → `luaniikvi.online` |
| Secret/env | `ops/.env` (gitignored) | `DATABASE_URL` (role `messaging_app`), `ACCESS_TOKEN_SECRET`, `HOST`, `PORT` |
| APK | `:app` release, endpoint mặc định domain | `gradle.properties: appApiBaseUrl` |

## 2. Lệnh thường dùng

Lần đầu trên checkout sạch: tạo file env từ mẫu (`.env` bị gitignore, `.env.example` được track).

```powershell
Copy-Item ops\.env.example ops\.env
# điền DATABASE_URL, ACCESS_TOKEN_SECRET; TURN_SECRET sinh bằng: node ops\init-turn.mjs
node ops\env-audit.mjs        # phải in RESULT env_audit=ok
```

```powershell
# Khởi tạo từ schema.sql trên DB trống hoặc kiểm tra checksum khi chạy lại
cd server
$env:DATABASE_URL = '<từ ops/.env>'
npm run db:migrate

# Build artifact nếu source đổi
npm run build

# Chạy nền (log ở ops/server-prod*.log, PID ở ops/server-prod.pid)
powershell -ExecutionPolicy Bypass -File ops\start-server.ps1 -Background

# Dừng
powershell -ExecutionPolicy Bypass -File ops\stop-server.ps1

# Kiểm tra local + public
Invoke-RestMethod http://127.0.0.1:3101/health
Invoke-RestMethod http://127.0.0.1:3101/ready
Invoke-RestMethod https://luaniikvi.online/health
Invoke-RestMethod https://luaniikvi.online/ready
```

## 3. Tự khởi động lại

- **Có admin:** `ops\install-autostart.ps1` tạo Scheduled Task chạy khi logon, tự restart 5 lần
  trong 5 phút nếu tiến trình chết. Gỡ: `-Unregister`.
- **Không admin:** `ops\install-startup-shortcut.ps1` đặt shortcut trong Startup folder (chạy ẩn,
  nền). Không có crash-restart; phải tự chạy lại `start-server.ps1` nếu chết.
- Connector `cloudflared` cần đăng ký riêng (service hoặc cùng shortcut) — tunnel đang connected
  không bảo đảm connector sống sau reboot.

## 4. Kiểm chứng nhanh sau (re)start

```powershell
node ops\realtime-smoke.cjs     # realtime qua domain
node ops\api-matrix.cjs         # 62 API + IDOR, in "69/69 PASS"
```

## 5. Quyền database

- Role phục vụ app là **`messaging_app`**: `LOGIN`, `NOSUPERUSER`, `NOCREATEDB`, `NOCREATEROLE`;
  chỉ `SELECT/INSERT/UPDATE/DELETE` trên `domain`, `messaging`, `public` + `USAGE/SELECT` trên
  sequence, `EXECUTE` trên function. Default privileges đã set để bảng mới tự có quyền.
- Role `messaging_owner` (owner superuser) chỉ dùng để khởi tạo schema và sao lưu, không cấp cho runtime.
- Khởi tạo schema bằng role owner qua `npm run db:migrate` với `DATABASE_URL` của owner.

## 6. Sự cố thường gặp

(Các sự cố đã gặp và cách chữa nằm ở mục 10 bên dưới, cùng với provider.)

## 7. Provider (TURN, email, FCM)

| Thành phần | Bật bằng | Kiểm tra |
| --- | --- | --- |
| TURN relay | `docker compose -f infra/turn.compose.yml --env-file ops/.env up -d`; server cần `TURN_URLS` + `TURN_SECRET` | `node ops\turn-check.mjs` → `allocate ok ... relayed=true` |
| Email reset | `RESET_DELIVERY_MODULE=file:///.../ops/reset-delivery.mjs` + `MAILJET_API_KEY`/`MAILJET_SECRET_KEY` | `node ops\smtp-probe.mjs` → `RESULT auth=ok` |
| FCM push | `PUSH_PROVIDER=fcm`, `FCM_PROJECT_ID`, `FCM_TOKEN_PROVIDER_MODULE=file:///.../ops/fcm-token-provider.mjs`, `FCM_SERVICE_ACCOUNT_FILE=ops/fcm-service-account.json` | log boot `Push provider state`, rồi `SELECT count(*) FROM messaging.push_outbox WHERE status='dead'` |

Tất cả giá trị trên nằm trong `ops/.env` (gitignored). Kiểm không lộ secret:

```powershell
node ops\env-audit.mjs          # chỉ in độ dài/presence
```

Provider hỏng **không** được làm mất tin nhắn: `node ops\provider-failure-check.mjs` phải `6/6`.

## 8. Kiểm chứng sức chịu đựng

```powershell
node ops\recovery-cycles.mjs --cycles 20      # phục hồi sau mất mạng
node ops\realtime-soak.mjs --idle 90          # WebSocket sống qua idle proxy timeout
node ops\reconnect-check.mjs                   # restart backend thật, đo thời gian phục hồi
node ops\soak.cjs                              # tài nguyên dài hạn (SOAK_MINUTES=15)
node ops\backup-drill.mjs                      # backup + restore + checksum
node ops\fault-drill.mjs http://127.0.0.1:3102 android-app-server-staging-pg   # DB mất/nối lại trên staging
```

## 9. Giám sát ngoài host

Xem `docs/qa/MONITORING.md` (UptimeRobot free, 3 monitor, 5 phút). Sau khi tạo monitor, **phải** thử
một lần dừng backend để xác nhận email cảnh báo thật sự tới.

## 10. Sự cố đã gặp và cách chữa

| Triệu chứng | Nguyên nhân | Cách chữa |
| --- | --- | --- |
| Server thoát ngay khi PostgreSQL restart | `pg.Pool` phát `'error'` không có listener | Đã sửa: `pool.on('error', () => {})` trong `foundation/db.ts` |
| `pg_restore: could not read from input file: end of file` | Pipe dump nhị phân qua PowerShell | Dump trong container rồi `docker cp` (xem `ops/backup-drill.mjs`) |
| Load 30 phút fail `history status 401` | Access token hết hạn giữa phiên | Harness đã refresh như client thật |

| Triệu chứng | Nguyên nhân | Xử lý |
| --- | --- | --- |
| public 502, local không listener | backend chưa chạy / boot fail | xem `ops/server-prod.err.log`; sửa env rồi start lại |
| boot log "DATABASE_URL is required" | thiếu env | kiểm `ops/.env` nạp đúng |
| `/ready` 500 | DB/schema lỗi | `npm run db:migrate`, kiểm container `docker ps` |
| 502 dù local 200 | connector chết | khởi động lại `cloudflared` |
| 401 sau login | token hết hạn | app tự refresh; nếu refresh lỗi thì đăng nhập lại |
