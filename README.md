# AndroidMessageApp

## Trang tải Messy cho Android

Mã web nằm trong `website/src`. Tranh bờ biển chỉ xuất hiện trên website.
Khi chưa có phiên đăng nhập, Android mở trực tiếp biểu mẫu email và mật khẩu.
Web tĩnh tự phục vụ hình ảnh, phông chữ, mã QR và APK.

Từ thư mục có `gradlew.bat`, dùng PowerShell với Node.js, JDK và Android SDK
Build Tools 36.0.0 đã cài. Khi chỉ đổi lời giới thiệu trên web, có thể dùng lại
APK debug đã build và bỏ qua bước Gradle.

```powershell
Set-Location website
npm.cmd ci
npm.cmd run art
Set-Location ..
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest
Set-Location website
npm.cmd run package
npm.cmd test
npm.cmd run preview
```

Mở http://127.0.0.1:4173/messy/ trên máy tính. Để thử QR trên điện thoại cùng
Wi-Fi, chạy `npm.cmd run preview -- 192.168.1.10` với địa chỉ IPv4 Wi-Fi thực tế
của máy thay cho địa chỉ ví dụ. Dừng máy chủ xem trước bằng Ctrl+C.
Chạy kiểm thử web cần Chrome. Bộ kiểm thử mở máy chủ cục bộ riêng, kiểm tra
8 kích thước màn hình, giải mã QR trực tiếp từ 6 ảnh chụp cửa sổ trình duyệt
và so sánh SHA-256 của APK sau khi tải.

Lệnh đóng gói kiểm tra chữ ký APK debug, đọc phiên bản và dung lượng trực tiếp
từ tệp, rồi tạo `website/dist` và `build/Messy-<phiên bản>-debug-website.zip`.
Gửi ZIP cho quản trị viên VPS theo [hướng dẫn](website/deploy.txt). Trang được
cấu hình tại `/messy/`, mã QR lấy URL theo tên miền đang truy cập. Bản này dùng
để thử nghiệm. Khi chuyển sang bản release cần thay chính sách kiểm tra debug
trong `website/scripts/build.mjs` và ký APK bằng khóa phát hành.

Tranh bờ biển được vẽ từ các tệp SVG trong `website/illustrations` và
`website/scripts/art.mjs`. Chạy `npm.cmd run art` để xuất lại ảnh ngang và ảnh dọc
cho website. Các cuộc trò chuyện trong bưu thiếp là nội dung
minh họa. Nút sóng âm phát âm thanh tổng hợp trong trình duyệt khi người xem
chủ động bật. Phông Be Vietnam Pro và Lora đi kèm giấy phép trong gói web.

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

## Chạy backend bằng Docker Compose

Dùng Docker Compose v2 trở lên. Từ thư mục gốc, sao chép `ops/.env.example` thành
`ops/.env` một lần. Giữ riêng file này trên máy triển khai.

- Thay `N1_DB_PASSWORD`, `APP_RUN_PASSWORD`, `ACCESS_TOKEN_SECRET` và `TURN_SECRET` bằng
  bốn giá trị ngẫu nhiên khác nhau. Trên Linux có thể chạy `openssl rand -hex 32` cho mỗi giá trị.
- Đặt `TURN_EXTERNAL_IP` bằng IPv4 public của VPS. Khi thử cùng Wi-Fi, dùng IPv4 LAN của máy chạy Docker.
  Xóa dòng `TURN_URLS=turn:127.0.0.1:3478?transport=udp` nếu dùng file cấu hình cũ.
- Có thể để `PUSH_PROVIDER=disabled` và các biến FCM trống khi chưa dùng thông báo đẩy.
  Nếu bật FCM, xem [hướng dẫn push](server/PUSH.md).

Cài mới và cập nhật dùng chung một lệnh.

```sh
docker compose -f infra/compose.app.yml --env-file ops/.env up -d --build
```

Compose chờ PostgreSQL sẵn sàng, chạy `db-init` bằng quyền chủ sở hữu rồi mới mở API.
`db-init` tạo bảng từ [server/schema.sql](server/schema.sql), tạo role ứng dụng khi chưa có
và cấp quyền đọc ghi. Khi chạy lại, job kiểm tra checksum, nâng cấp các phiên bản cũ
đã biết trong một giao dịch và dừng nếu không nhận diện được cấu trúc. Job kết thúc
với mã 0 là bình thường. API chỉ nhận tài khoản ứng dụng. Với volume có sẵn, giữ
đúng tên role và mật khẩu đã dùng để tạo volume. Sao lưu trước mỗi lần nâng cấp.

```sh
docker compose -f infra/compose.app.yml --env-file ops/.env ps -a
curl -fsS http://127.0.0.1:3101/ready
```

### Cập nhật VPS đang dùng

Trong PowerShell ở thư mục gốc, chạy một trong hai lệnh dưới đây. Script dùng
SSH và SCP, xác minh máy chủ trong `known_hosts` và kiểm tra SHA-256 của gói tải lên.

```powershell
.\ops\publish-vps.ps1 -CheckOnly
.\ops\publish-vps.ps1
```

Đích mặc định là `ubuntu@134.185.81.61`, thư mục `/opt/luan-backend`. Dùng
`-IdentityFile` nếu lưu khóa SSH ngoài thư mục dự án. Script chỉ chuyển mã backend.
Database, `ops/.env`, tài khoản dịch vụ Firebase và cấu hình Caddy được giữ nguyên.
Khi thay đổi tuyến Caddy, kiểm tra và nạp lại riêng trên máy chủ.
Với đích mặc định, cả hai lệnh đều kiểm tra thêm HTTPS từ máy tính. Nếu thấy
cảnh báo về DNS hoặc TLS, API nội bộ đã sẵn sàng nhưng chưa xác nhận được
ứng dụng đang đi vào VPS. Khi chuyển từ Tunnel, giữ máy cũ đến khi kiểm tra
xong tuyến mới và đối chiếu các thay đổi dữ liệu phát sinh trong lúc chuyển.

Trên VPS, `sh ops/deploy-vps.sh` dùng Compose riêng `luan-backend` với
`infra/compose.app.yml` và `infra/compose.vps.yml`. API nghe tại `127.0.0.1:3101`,
PostgreSQL chỉ nằm trong mạng Docker. Dùng lệnh sau để xem trạng thái từ thư mục triển khai.

```sh
sudo docker compose -p luan-backend -f infra/compose.app.yml -f infra/compose.vps.yml --env-file ops/.env ps -a
```

### Dựng VPS mới

Chạy `node ops/package-vps.mjs` rồi chép `build/messy-vps.tar.gz` vào thư mục
riêng trên VPS Linux có Docker Compose v2.24.4 trở lên. Thay IP ví dụ bằng IP public.

```sh
tar -xzf messy-vps.tar.gz
sh ops/deploy-vps.sh 203.0.113.10
curl -fsS http://127.0.0.1:3101/ready
```

Nếu chưa có `ops/.env`, script tạo thông tin đăng nhập ngẫu nhiên, mặc định tắt FCM
và email. Cấu hình dịch vụ theo `ops/.env.example`. Đặt tài khoản dịch vụ FCM trong
`ops/fcm-service-account.json` trước khi bật FCM. Khi chuyển hệ thống có dữ liệu,
phục hồi bản sao PostgreSQL riêng và giữ khóa ký của API để các phiên tiếp tục hoạt động.

### HTTPS và cuộc gọi

Caddy trên máy chủ phục vụ nhiều tên miền. Thêm khối trong `infra/Caddyfile.luan`
đúng một lần vào Caddyfile đang dùng, kiểm tra cấu hình rồi nạp lại. Mở TCP 80/443,
trỏ bản ghi A của `luaniikvi.online` đến IP public. Khi Caddy có chứng chỉ hợp lệ,
có thể bật Cloudflare Proxied và Full (strict). Kiểm tra `https://luaniikvi.online/ready`
trả HTTP 200 cùng header `X-Backend: luan-backend`.

Trên VPS hiện tại, hai Compose dùng hai TURN riêng với hai khóa riêng.
Dải UDP 62000–62199 đã được mở trên Oracle. Giữ các cổng theo bảng dưới
để hai dịch vụ không cấp trùng cổng relay.

| Dịch vụ | Cổng kết nối UDP | Dải cổng relay UDP |
| --- | --- | --- |
| `luan-backend` | 62199 | 62158–62198 |
| `chatapp` | 3478 | 62000–62157 |

Trong `/opt/luan-backend/ops/.env`, đặt `TURN_PORT=62199`, `TURN_MIN_PORT=62158`,
`TURN_MAX_PORT=62198` và `TURN_EXTERNAL_IP` bằng IP public của VPS. Để trống
`TURN_URLS` để API tự tạo URL UDP. Mỗi cổng relay phải ánh xạ đúng số cổng
trong container. Khi dựng trên máy khác, chọn các cổng UDP khả dụng ở cả
firewall và nhà cung cấp. Không cần tạo bản ghi DNS cho TURN khi dùng IP.
Nếu mạng của người gọi chặn UDP, cấu hình này không có TURN qua TCP để dự phòng.

Sau khi cập nhật, thử cấp cổng và truyền dữ liệu theo cả hai chiều từ bên ngoài
VPS, kể cả trường hợp hai máy cùng sử dụng TURN. Coturn ánh xạ địa chỉ public
của chính nó về IP container khi hai đầu đều dùng relay. Cấu hình VPS cho phép
riêng IP này và tiếp tục chặn các địa chỉ nội bộ khác.

#### Đổi từ Cloudflare Tunnel sang VPS hiện tại

1. Vào Cloudflare, chọn `luaniikvi.online` → **DNS → Records**. Chụp lại
   cấu hình của dòng có **Name** là `luaniikvi.online` (tên miền gốc, ký hiệu `@`).
2. Chọn **Edit**, đổi **Type** thành `A`, **Name** thành `@`, **IPv4 address**
   thành `134.185.81.61`. Đặt **Proxy status** ở **DNS only** (mây xám),
   **TTL** ở **Auto** rồi lưu. Giữ nguyên các bản ghi mail và tên miền con.
   Nếu có nhiều dòng A/AAAA cho tên miền gốc, kiểm tra từng đích trước khi thay đổi.
3. Chờ Caddy cấp chứng chỉ. Chạy `.\ops\publish-vps.ps1 -CheckOnly` trong
   PowerShell. Khi thấy `Public HTTPS confirmed luan-backend.`, kiểm tra
   đăng nhập, tải tệp và gửi tin nhắn trên điện thoại. Chỉ ngừng tuyến cũ sau khi
   đã đối chiếu dữ liệu. Nếu cần quay lại, dùng bản ghi đã lưu ở bước 1 và
   đối chiếu những thay đổi trên VPS trước khi cho phép ghi ở máy cũ.

## Lệnh thường dùng trên máy phát triển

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
Lần chạy `up` tiếp theo sẽ tự tạo schema trống và cấp quyền cho `messaging_app`.

```powershell
docker compose -f infra\compose.app.yml --env-file ops\.env down -v
```

## Cấu hình

Project `android-app-server` có ba dịch vụ chạy liên tục và một job khởi tạo.

| Service | Vai trò | Image |
| --- | --- | --- |
| `postgres` | Database, port nội bộ 5432 | `postgres:17.7-alpine` |
| `turn` | TURN relay cho gọi thoại/video, port 3478 | `coturn/coturn:4.6.2` |
| `db-init` | Khởi tạo hoặc nâng cấp PostgreSQL một lần | dùng chung image với API |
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
