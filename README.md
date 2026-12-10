# AndroidMessageApp — chạy backend

Backend gồm API domain (N1), messaging và Socket.IO (N2). Hướng dẫn này chạy Node.js trên máy và PostgreSQL trong Docker. Các lệnh dùng PowerShell, bắt đầu từ thư mục gốc repository.

## Yêu cầu

- Node.js 24.x và npm.
- Docker Desktop đang chạy với Linux containers.
- Cổng `3101` cho backend và `54311` cho PostgreSQL còn trống.

## 1. Cài dependencies

```powershell
cd server
npm ci
npm ci --prefix src/messaging
cd ..
```

Cần cài cả hai bộ dependencies vì N2 có `package.json` riêng.

## 2. Tạo cấu hình local

Nếu chưa có `infra/n1.local.env`, tạo từ mẫu:

```powershell
Copy-Item infra/n1.env.example infra/n1.local.env
```

Mở `infra/n1.local.env`, thay hai giá trị mẫu bằng mật khẩu và secret riêng. `ACCESS_TOKEN_SECRET` cần ít nhất 32 byte. Với mật khẩu chứa ký tự đặc biệt, phải URL-encode mật khẩu trong `DATABASE_URL`.

```dotenv
N1_DB_PASSWORD=<mat_khau_postgres>
ACCESS_TOKEN_SECRET=<secret_ngau_nhien_it_nhat_32_byte>
DATABASE_URL=postgresql://chianv_n1:<mat_khau_postgres>@127.0.0.1:54311/chianv_n1_dev
PORT=3101
HOST=127.0.0.1
```

Thay toàn bộ phần `<...>`. Có thể tạo mỗi giá trị bằng lệnh PowerShell sau, chạy hai lần để lấy hai giá trị khác nhau:

```powershell
[guid]::NewGuid().ToString('N')
```

File `infra/n1.local.env` được Git bỏ qua. Giữ lại file này cho các lần chạy sau; đổi `N1_DB_PASSWORD` trong file không tự đổi mật khẩu của database đã tạo.

## 3. Khởi động PostgreSQL

Từ thư mục gốc:

```powershell
docker compose --env-file infra/n1.local.env -f infra/compose.yml up -d --wait postgres
```

Database: `chianv_n1_dev`, user: `chianv_n1`, địa chỉ: `127.0.0.1:54311`. Dữ liệu được giữ trong Docker volume khi dừng container.

## 4. Chạy migration và backend

```powershell
cd server
node --env-file=../infra/n1.local.env --import tsx ../scripts/db/migrate.ts
node --env-file=../infra/n1.local.env --import tsx src/bootstrap/server.ts
```

Chỉ chạy lệnh thứ hai sau khi migration báo `Migrations applied and checksums verified`. Giữ terminal mở; nhấn `Ctrl+C` để dừng backend.

Lệnh trên chạy backend tích hợp N1 + N2. `npm run dev` và `npm start` hiện dùng entrypoint N1 riêng, không tự bật messaging.

## 5. Kiểm tra server

Mở terminal khác:

```powershell
Invoke-RestMethod http://127.0.0.1:3101/health
Invoke-RestMethod http://127.0.0.1:3101/ready
```

`/health` trả `data.status = ok`; `/ready` trả `data.database = connected`.

- API: `http://127.0.0.1:3101/api/v1`
- Socket.IO namespace: `http://127.0.0.1:3101/v1`

Nếu gọi từ Android Emulator, dùng host `10.0.2.2` thay cho `127.0.0.1`.

## Chạy lại và dừng

Những lần sau, chạy lại bước 3 và bước 4. Migration kiểm tra checksum và bỏ qua các migration đã áp dụng.

Sau khi dừng Node.js bằng `Ctrl+C`, có thể dừng PostgreSQL từ thư mục gốc:

```powershell
docker compose --env-file infra/n1.local.env -f infra/compose.yml stop postgres
```

## Lỗi thường gặp

| Hiện tượng | Cách xử lý |
| --- | --- |
| Docker không kết nối được | Mở Docker Desktop, đợi engine sẵn sàng rồi chạy lại bước 3. |
| Thiếu module khi chạy Node.js | Chạy cả hai lệnh `npm ci` ở bước 1. |
| Startup thất bại hoặc thiếu bảng | Kiểm tra `DATABASE_URL`, mật khẩu và kết quả migration. Lệnh Node.js phải chạy trong `server/`. |
| `EADDRINUSE` hoặc cổng đã được dùng | Dừng server cũ hoặc đổi `PORT` trong file local. |
| Quên mật khẩu database đã tạo | Dùng lại cấu hình cũ hoặc đổi mật khẩu trong PostgreSQL; không xóa volume nếu cần giữ dữ liệu. |

Email đặt lại mật khẩu, FCM push và TURN cần cấu hình provider riêng. Khởi động theo hướng dẫn này chưa bật các dịch vụ đó.
