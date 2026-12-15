# Messy · Ứng dụng Android

1. Trong Android Studio, chọn **File → Open** và mở thư mục chứa đồng thời `settings.gradle.kts`, `gradlew.bat` và `app`. Khi giải nén gói bàn giao, đây là thư mục `Messy`. Nếu có hai thư mục trùng tên lồng nhau, hãy chọn thư mục bên trong.
2. Dùng Gradle Wrapper của dự án, JDK 25 (có thể dùng JBR 25 đi kèm Android Studio), Android SDK Platform 37 và Build Tools 36.0.0. Mức mã nguồn Java là 11. Đợi Gradle Sync kết thúc.
3. Khi Android Studio hiển thị **AndroidMessageApp**, chọn cấu hình **app**, thiết bị Android 11 trở lên và nhấn **Shift + F10**. Ứng dụng dùng địa chỉ API đã cấu hình trong `gradle.properties`.

Có thể kiểm tra trực tiếp từ Terminal của Android Studio tại thư mục này.

```powershell
.\gradlew.bat :app:assembleDebug
.\gradlew.bat build --max-workers=2
```

APK thử nghiệm nằm tại `app/build/outputs/apk/debug/app-debug.apk`. Xem [hướng dẫn cấu hình và kiểm thử](docs/ui-handover/BUILD_AND_TEST_GUIDE.md) khi cần chạy trên máy khác.

# AndroidMessageApp — Backend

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

# Xoá sạch, kể cả database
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
