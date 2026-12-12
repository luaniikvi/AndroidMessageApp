# Runbook triển khai — PC + cloudflared → luaniikvi.online

Cập nhật: **12/12/2026**. Phạm vi: một máy Windows chạy backend + connector, DB PostgreSQL trong
Docker. Đây là hồ sơ tái lập cho `OPS-01`/`NET-09`; các mục đo backup/soak/monitor vẫn mở.

## 1. Thành phần và vị trí

| Thành phần | Vị trí | Ghi chú |
| --- | --- | --- |
| Backend (N1+N2 tích hợp) | `F:\AndroidStudioProjects\AndroidMessageApp\server` | artifact `dist/server/src/bootstrap/main.js` |
| PostgreSQL 17 | Docker container `chianv-n1-postgres-1` | `127.0.0.1:54311`, DB `chianv_n1_dev` |
| Connector | `cloudflared` chạy cùng máy | ingress `http://localhost:3101` → `luaniikvi.online` |
| Secret/env | `ops/prod.env` (gitignored) | `DATABASE_URL` (role `chianv_app`), `ACCESS_TOKEN_SECRET`, `HOST`, `PORT` |
| APK | `:app` release, endpoint mặc định domain | `gradle.properties: appApiBaseUrl` |

## 2. Lệnh thường dùng

```powershell
# Áp migration (idempotent, verify checksum)
cd server
$env:DATABASE_URL = '<từ ops/prod.env>'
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

- Role phục vụ app là **`chianv_app`**: `LOGIN`, `NOSUPERUSER`, `NOCREATEDB`, `NOCREATEROLE`;
  chỉ `SELECT/INSERT/UPDATE/DELETE` trên `domain`, `messaging`, `public` + `USAGE/SELECT` trên
  sequence, `EXECUTE` trên function. Default privileges đã set để bảng mới tự có quyền.
- Role `chianv_n1` (owner superuser) chỉ dùng cho migration/backup, không cấp cho runtime.
- Migration chạy bằng role owner: `npm run db:migrate` với `DATABASE_URL` của owner.

## 6. Sự cố thường gặp
| Triệu chứng | Nguyên nhân | Xử lý |
| --- | --- | --- |
| public 502, local không listener | backend chưa chạy / boot fail | xem `ops/server-prod.err.log`; sửa env rồi start lại |
| boot log "DATABASE_URL is required" | thiếu env | kiểm `ops/prod.env` nạp đúng |
| `/ready` 500 | DB/migration lỗi | `npm run db:migrate`, kiểm container `docker ps` |
| 502 dù local 200 | connector chết | khởi động lại `cloudflared` |
| 401 sau login | token hết hạn | app tự refresh; nếu refresh lỗi thì đăng nhập lại |
