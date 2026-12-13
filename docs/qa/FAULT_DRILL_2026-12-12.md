# Diễn tập sự cố — 12/12 đêm (OPS-06)

Chạy trên **staging riêng** (`android-app-server-staging-pg` cổng 54312, server cổng 3102), không chạm hệ thống
triển khai. Script: `ops/fault-drill.mjs`.

## Kết quả

| Bước | Kết quả |
| --- | --- |
| setup (2 tài khoản + conversation) | PASS |
| gửi tin trước sự cố | PASS `201` |
| **DB bị dừng khi đang có request** | PASS — request trả `500` trong **4 ms**, không treo |
| DB bật lại | PASS — `db reconnect recovered=true` |
| dữ liệu đã commit | PASS — tin "before outage" vẫn còn |
| dữ liệu ma | PASS — tin "during outage" **không** được ghi |

`RESULT fault_drill=ok passed=6/6`

## Lỗi production phát hiện và đã sửa

Lần chạy đầu **làm server chết** thay vì trả lỗi:

```
throw er; // Unhandled 'error' event
error: terminating connection due to administrator command
Emitted 'error' event on BoundPool instance at:
    at Client.idleListener (pg-pool/index.js:62:10)
```

`pg.Pool` phát sự kiện `'error'` khi một client idle mất kết nối (PostgreSQL restart, mạng đứt,
`pg_terminate_backend`). Không có listener → Node coi là lỗi unhandled → **tiến trình chết**, nên một
lần DB chớp tắt sẽ làm sập API thay vì chỉ làm hỏng request đó.

Sửa trong `server/src/foundation/db.ts`:

```ts
const pool = new pg.Pool(options);
// Idle-client disconnects must not kill the process; requests fail on their own path.
pool.on('error', () => {});
return pool;
```

Sau khi sửa, cùng kịch bản cho `status=500 in 4ms` và server ở lại `health=ok`.

## Cách chạy lại

```powershell
docker run -d --name android-app-server-staging-pg -e POSTGRES_PASSWORD=stagingpass `
  -e POSTGRES_DB=messaging_dev -p 127.0.0.1:54312:5432 postgres:17.7-alpine
cd server; $env:DATABASE_URL='postgresql://postgres:stagingpass@127.0.0.1:54312/messaging_dev'
npx tsx ..\scripts\db\migrate.ts
# server staging trên 3102, rồi:
node ops\fault-drill.mjs http://127.0.0.1:3102 android-app-server-staging-pg
```

## Giới hạn

- Chưa diễn tập: connector mất mạng, provider 429/5xx, disk gần đầy, worker chết giữa chừng.
- Chưa đo RPO/RTO ở đây (xem `OPS-03`).
