# AndroidMessageApp

## Android

Ứng dụng dùng một Gradle module `:app`, Java/XML/ViewBinding/LiveData và MVVM theo
package tính năng. Source nằm trong `app/src/main/java/com/example/androidmessageapp/`.
Xem [cấu trúc và quy tắc kiến trúc](docs/ARCHITECTURE.md).

```powershell
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
```

APK debug: `app/build/outputs/apk/debug/app-debug.apk`.
Endpoint lấy từ `appApiBaseUrl` trong `gradle.properties`; bản debug mặc định tắt
FCM, bật riêng bằng các Gradle property `appPushProvider` và `appFcm*`.

## Chạy server

**Yêu cầu:** Docker Desktop.

**1. Tạo file cấu hình** (chỉ lần đầu):

```powershell
Copy-Item ops\.env.example ops\.env
```

Mở `ops\.env` và điền các giá trị — mỗi biến đều có comment ngay phía trên. Bắt buộc phải có:

| Biến | Ý nghĩa |
| --- | --- |
| `N1_DB_PASSWORD` | Mật khẩu PostgreSQL |
| `APP_RUN_PASSWORD` | Mật khẩu role server dùng để kết nối DB |
| `ACCESS_TOKEN_SECRET` | Chuỗi ngẫu nhiên ≥ 32 byte |
| `TURN_SECRET` | Secret chia sẻ với coturn |

**2. Chạy:**

```powershell
docker compose -f infra\compose.app.yml --env-file ops\.env up -d --build
```

**3. Kiểm tra:**

```powershell
docker compose -f infra\compose.app.yml --env-file ops\.env ps
Invoke-RestMethod http://127.0.0.1:3101/health
```

Kết quả mong đợi — 3 service trong project `android-app-server`:

```
NAME                          STATUS
android-app-server-postgres   Up (healthy)
android-app-server-turn       Up (healthy)
android-app-server-api        Up
```

Server lắng nghe tại `http://127.0.0.1:3101`, API dưới tiền tố `/api/v1`.

### Nâng cấp database sau khi đổi `server/schema.sql`

Container API dùng role `messaging_app` (không phải chủ bảng) nên **không tự migrate**. Khi
`server/schema.sql` thay đổi, API sẽ từ chối khởi động (và ghi log `Database schema is out of
date`) cho tới khi chạy migrate bằng role chủ sở hữu `messaging_owner`:

```powershell
cd server
$env:DATABASE_URL = "postgresql://messaging_owner:<N1_DB_PASSWORD>@127.0.0.1:54311/messaging_dev"
node dist/scripts/db/migrate.js   # hoặc: npx tsx ..\scripts\db\migrate.ts
Remove-Item Env:DATABASE_URL
```

Thay `<N1_DB_PASSWORD>` bằng giá trị trong `ops\\.env`. Nếu bỏ qua bước này, mọi request sẽ trả
`500 INTERNAL_ERROR` và app hiển thị "Không thể hoàn tất thao tác" / "Máy chủ đang gặp sự cố".


## Lệnh thường dùng

```powershell
# Xem log
docker logs -f android-app-server-api

# Dừng
docker compose -f infra\compose.app.yml --env-file ops\.env stop

# Khởi động lại
docker compose -f infra\compose.app.yml --env-file ops\.env restart

# Dừng và xoá container (giữ nguyên dữ liệu)
docker compose -f infra\compose.app.yml --env-file ops\.env down
```

## Xóa dữ liệu PostgreSQL, giữ nguyên cấu trúc bảng

**Chỉ dùng cho môi trường phát triển.** Các lệnh sau xóa vĩnh viễn mọi tài khoản,
phiên đăng nhập, tin nhắn, tệp đính kèm và dữ liệu ứng dụng khác trong `messaging_dev`.
Hãy sao lưu trước nếu cần khôi phục.

Khi các container đang chạy, dùng PowerShell để tạm dừng API, xóa dữ liệu rồi bật lại API.

```powershell
docker stop android-app-server-api
docker exec android-app-server-postgres psql -X -U messaging_owner -d messaging_dev -v ON_ERROR_STOP=1 -c "TRUNCATE TABLE domain.users CASCADE;"
docker start android-app-server-api
```

Trong [schema hiện tại](server/schema.sql), `CASCADE` đi theo các khóa ngoại và xóa
dữ liệu ở cả 29 bảng thuộc `domain` và `messaging`. Các dòng `NOTICE` liệt kê bảng
liên quan là bình thường. Khi thấy `TRUNCATE TABLE`, bạn có thể đăng ký tài khoản mới
sau khi API khởi động. Lệnh giữ nguyên bảng, quyền truy cập và `public.schema_migrations`.

### Xóa cả volume PostgreSQL

**Chỉ dùng khi muốn bỏ toàn bộ cụm PostgreSQL.** Lệnh dưới đây xóa các container
và volume chứa mọi database, cấu trúc bảng và role PostgreSQL của dự án.
Bạn sẽ phải khởi tạo lại schema và cấp lại quyền cho `messaging_app`.

```powershell
docker compose -f infra\compose.app.yml --env-file ops\.env down -v
```

## Cấu hình

Một compose project tên `android-app-server` gồm 3 service:

| Service | Vai trò | Image |
| --- | --- | --- |
| `postgres` | Database, port nội bộ 5432 | `postgres:17.7-alpine` |
| `turn` | TURN relay cho gọi thoại/video, port 3478 | `coturn/coturn:4.6.2` |
| `server` | API Node.js, port 3101 | build từ `server/Dockerfile` |

Dữ liệu nằm trong volume `android-app-server_postgres-data`, không mất khi `down` hay rebuild.

Server đọc cấu hình từ `ops\.env`. File này chứa secret nên **đã bị gitignore** — không commit.

## Kết nối database từ DBeaver

PostgreSQL publish ra `127.0.0.1:54311` để client trên máy host kết nối trực tiếp.

Tạo connection mới trong DBeaver:

| Trường | Giá trị |
| --- | --- |
| Host | `127.0.0.1` |
| Port | `54311` |
| Database | `messaging_dev` |
| Username | `messaging_app` (role app) hoặc `messaging_owner` (superuser) |
| Password | giá trị `APP_RUN_PASSWORD` / `N1_DB_PASSWORD` trong `ops\.env` |

Cấu hình này mặc định chỉ mở trên loopback nên **không ai từ ngoài máy truy cập được**. Nếu cần đổi port, sửa dòng `ports` của service `postgres` trong `infra/compose.app.yml` rồi chạy lại lệnh `up -d`.

Hai schema chính trong database:

| Schema | Nội dung |
| --- | --- |
| `domain` | user, credentials, conversations, password resets |
| `messaging` | messages, outbox, device tokens, read cursors |


## Tính năng tuỳ chọn

Các provider dưới đây mặc định tắt. Server vẫn khởi động bình thường nếu không cấu hình; chỉ tính năng tương ứng bị tắt.

| Tính năng | Cần cấu hình |
| --- | --- |
| Push notification (FCM) | `PUSH_PROVIDER=fcm`, `FCM_PROJECT_ID`, và file service account đặt tại `ops/fcm-service-account.json` |
| Email đặt lại mật khẩu | `MAILJET_API_KEY`, `MAILJET_SECRET_KEY`, `RESET_FROM` |

Kiểm tra provider đã nạp chưa:

```powershell
docker logs android-app-server-api | Select-String "Push provider state|Provider configuration"
```

Log sẽ hiện `{"pushProvider":"fcm"}` và `{"resetDelivery":true,"turn":true}` khi đã cấu hình đúng.
