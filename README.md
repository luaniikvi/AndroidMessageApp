# AndroidMessageApp

Backend gồm API domain (N1), messaging và Socket.IO (N2). Hướng dẫn này chạy Node.js trên máy và PostgreSQL trong Docker. Các lệnh dùng PowerShell, bắt đầu từ thư mục gốc repository.

## Kiến trúc và trạng thái tích hợp

Android gồm APK `:app`, thư viện điều phối `:app-shell`, các module foundation/feature và APK demo riêng. Backend tích hợp N1 + N2 trong một tiến trình; `contracts/` giữ hợp đồng dùng chung. Xem [ranh giới module và entrypoint](docs/ARCHITECTURE.md).

Lớp UI và tầng dữ liệu cục bộ của `:app` theo MVVM (`ui/`, `domain/`, `data/local`, `di/`); xem [kiến trúc MVVM của :app](docs/ARCHITECTURE_MVVM.md).

APK chính dùng `ProductionApplication`, session mã hóa và backend tích hợp. Các bước T01–T13 đã có kiểm tra local; xem [phạm vi xác minh](docs/ARCHITECTURE.md). Kiểm tra candidate merge cuối và GitHub Actions là các bước riêng. Live FCM chưa chạy.

## Yêu cầu chạy backend

- Node.js 24.x và npm.
- Docker Desktop đang chạy với Linux containers.
- Cổng `3101` cho backend và `54311` cho PostgreSQL còn trống.

## 1. Cài dependencies

```powershell
cd server
npm run deps:ci
cd ..
```

`deps:ci` chạy `npm ci` trong `server/`, rồi `npm ci --prefix src/messaging`. Đây là hai package có lockfile riêng, không phải npm workspace.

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
node --env-file=../infra/n1.local.env --import tsx src/bootstrap/main.ts
```

Chỉ chạy lệnh thứ hai sau khi migration báo `Migrations applied and checksums verified`. Giữ terminal mở; nhấn `Ctrl+C` để dừng backend.

Lệnh trên, `npm run dev` và `npm start` (sau `npm run build`) đều chạy backend tích hợp N1 + N2. Dùng `npm run dev:n1` hoặc `npm run start:n1` khi cần chế độ N1 riêng.

## 5. Kiểm tra server

Mở terminal khác:

```powershell
Invoke-RestMethod http://127.0.0.1:3101/health
Invoke-RestMethod http://127.0.0.1:3101/ready
```

`/health` trả `data.status = ok`; `/ready` trả `data.database = connected`.

- API: `http://127.0.0.1:3101/api/v1`
- Socket.IO namespace: `http://127.0.0.1:3101/v1`

Android Emulator truy cập host qua `10.0.2.2`. Endpoint HTTP trên dùng kiểm tra backend; `HttpApi` production trên Android yêu cầu HTTPS và đường dẫn kết thúc bằng `/api/v1/`. Xem [cấu hình Application](docs/ARCHITECTURE.md#android-application-và-route).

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

Email đặt lại mật khẩu và TURN cần provider riêng. Push mặc định tắt; cấu hình FCM theo phần dưới.

## Cấu hình push

`PUSH_PROVIDER=disabled` là mặc định: không tải provider, không gọi FCM; yêu cầu gửi push thất bại với `503 SERVICE_UNAVAILABLE`, không được tính là đã giao thông báo. Khi tắt, bỏ cả `FCM_PROJECT_ID` và `FCM_TOKEN_PROVIDER_MODULE`.

Để bật, triển khai module cấp OAuth token ngoài artifact rồi đặt ba biến môi trường:

```dotenv
PUSH_PROVIDER=fcm
FCM_PROJECT_ID=<firebase_project_id>
FCM_TOKEN_PROVIDER_MODULE=file:///absolute/path/to/provider.mjs
```

Module ES phải export `async createAccessTokenProvider()` trả về hàm async lấy access token hiện hành. Module triển khai chịu trách nhiệm lấy credentials và refresh token; không ghi khóa/token vào repo. Thay đường dẫn ví dụ bằng file URL tuyệt đối trên máy triển khai.

Thiếu/sai cấu hình hoặc không nạp được module làm startup thất bại. Lỗi cấp token, HTTP/authorization/network và timeout khi gửi trả lỗi chung `503 SERVICE_UNAVAILABLE`; cấp token và HTTP dùng chung giới hạn 10 giây. Push chạy sau commit dữ liệu, không có hàng đợi bền vững. N1-only không nạp push provider.

Xem [hợp đồng provider và Android](server/PUSH.md) để biết quyền OAuth, token thiết bị, payload và trách nhiệm receiver/token refresh. Test dùng stub HTTP, không gửi FCM thật.

## Kiểm tra backend

Trong `server/`, chạy `npm run check:backend` để kiểm tra tổng. Lệnh này gồm `check:offline` (không cần PostgreSQL ngoài) và `check:postgres` (cần database test riêng). `npm test` chỉ chạy nhóm offline.

Trước nhóm PostgreSQL, đặt `TEST_DATABASE_URL` trỏ tới database test có tên `chianv_n1_test` hoặc `chianv_server_test`; không dùng database dev hay file env local của app. Harness tạo database riêng cho từng test. Test messaging PostgreSQL tự tạo instance tạm.

Xem [các lệnh và yêu cầu kiểm tra](server/CHECKS.md) cùng [cách chạy artifact và Docker](server/RUNTIME.md).

## Kiểm tra CI và bàn giao

[Server workflow](.github/workflows/server.yml) chạy domain/migration và tích hợp PostgreSQL N1 + N2 HTTP/Socket.IO trên PR vào `main`, push `main` và `merge_group`. Checkout tích hợp dùng merge commit mặc định của PR; ownership kiểm tra head bằng code/rules từ base tin cậy. Tích hợp không phụ thuộc job ownership vốn chỉ chạy trên PR. N2 bắt buộc ở PR/main/queue; chỉ push nhánh N1 độc lập mới được thiếu N2.

[Contracts workflow](.github/workflows/contracts.yml) chạy trên push, PR và merge queue; so breaking OpenAPI với base chỉ trên PR. [Android workflow](.github/workflows/android.yml) build debug/release, lint/unit, demo device smoke và hành trình APK chính. Các job tổng hợp bắt buộc dependency thành công, kể cả khi dependency bị skip. Lệnh tương đương local nằm trong [CHECKS.md](server/CHECKS.md); kết quả local không chứng minh GitHub Actions hoặc branch protection đã chạy.

## Build Android từ clean checkout

Local đã kiểm tra bằng JDK 21; CI dùng JDK 25. Cần SDK platform 37.0 (API 37), Build Tools 36.0.0 và platform-tools. Đặt `JAVA_HOME` và `ANDROID_HOME` trong môi trường, hoặc tự cấu hình SDK trong `local.properties` không commit. Giữ wrapper, version catalog và Room schemas trong Git; không cần output build có sẵn.

Từ root repository:

```powershell
.\gradlew.bat :app:assembleDebug :app:assembleRelease :demo:identity:assembleDebug :demo:conversations:assembleDebug :demo:chat:assembleDebug lint testDebugUnitTest --max-workers=2 --console=plain
.\gradlew.bat -p android/demo/identity/standalone help :demo:identity:assembleDebug :demo:identity:testDebugUnitTest :demo:identity:lintDebug --max-workers=1 --console=plain
```

Trên Linux dùng `bash gradlew` thay `.\gradlew.bat`. Release artifact chưa ký không phải bản phát hành. Output nằm trong `build/` của mỗi module trong checkout. Standalone dùng chung output với root khi chạy cùng checkout, nên chạy tuần tự.

APK mặc định kết nối `https://luaniikvi.online/api/v1/` theo `appApiBaseUrl` trong `gradle.properties`. Có thể ghi đè bằng `-PappApiBaseUrl=https://your-test-host.example/api/v1/` khi build. Thiết bị phải tới được host và tin cậy chứng chỉ đúng hostname. Backend Node mặc định là HTTP, cần TLS reverse proxy phía trước. `10.0.2.2` chỉ giải quyết địa chỉ host, không thay HTTPS hay chứng chỉ. Thiếu/sai endpoint làm app hiển thị lỗi cấu hình.

Để kiểm tra APK chính với HTTPS test tự tạo, từ `server/` đặt `TEST_DATABASE_URL` tới PostgreSQL test riêng theo CHECKS.md, đặt `ANDROID_SERIAL` tới emulator dùng riêng rồi chạy `npm run test:android:main`. Cần dependencies của cả hai package, JDK/SDK, OpenSSL trên PATH và cổng 31443/adb reverse chưa dùng. Harness cài APK, xóa dữ liệu package test và chạy login/chat gửi-nhận/logout/restore/retry với Application thật. Harness dọn DB/proxy/reverse do nó tạo. Không dùng thiết bị, config hoặc dữ liệu thật. Xem [CHECKS.md](server/CHECKS.md).
