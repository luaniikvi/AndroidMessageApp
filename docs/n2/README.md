# Backend nhắn tin của người 2

> **Trạng thái: tài liệu lịch sử/demo (snapshot 08/12/2026), không phải hướng dẫn APK chính.** Các lệnh, cổng `3102`, PGlite và bearer token `alice`/`bob`/`outsider` bên dưới chỉ dùng để tái lập demo N2 độc lập; đây không phải credential production và không dùng được với APK chính/domain. Hướng dẫn hiện hành: [README gốc](../../README.md), [ARCHITECTURE](../ARCHITECTURE.md), [PUSH](../../server/PUSH.md), [CHECKS](../../server/CHECKS.md), [RUNTIME](../../server/RUNTIME.md).

Chạy lệnh từ thư mục gốc của AndroidMessageApp. Dùng Node.js 24 LTS hoặc mới hơn và npm.

```powershell
npm.cmd ci --prefix server/src/messaging
npm.cmd --prefix server/src/messaging run contracts:check
npm.cmd --prefix server/src/messaging test
npm.cmd --prefix server/src/messaging run demo
```

Demo mở tại `http://127.0.0.1:3102`. Dữ liệu nằm trong PostgreSQL nhúng PGlite và sẽ mất khi dừng. Ba bearer token cục bộ là `alice`, `bob`, `outsider`. Alice và Bob thuộc cùng hội thoại, outsider dùng để thử lỗi 403. Có thể đổi cổng bằng biến môi trường PORT. Socket.IO dùng namespace `/v1` và handshake `auth.accessToken`.

## Gửi một tin bằng PowerShell

Giữ cửa sổ demo đang chạy và mở PowerShell thứ hai tại thư mục dự án.

```powershell
$demo = Get-Content contracts/fixtures/messaging/demo.json -Raw | ConvertFrom-Json
$chat = "http://127.0.0.1:3102/api/v1/conversations/$($demo.conversationId)"
$body = @{type='TEXT'; text='Xin chào Bob'; clientMessageId=[guid]::NewGuid().ToString()} | ConvertTo-Json
Invoke-RestMethod -Method Post -Uri "$chat/messages" -Headers @{Authorization='Bearer alice'} -ContentType 'application/json; charset=utf-8' -Body $body
Invoke-RestMethod -Uri "$chat/messages" -Headers @{Authorization='Bearer bob'}
```

Gửi lại đúng `$body` sẽ trả cùng ID. Các test trong `server/tests/messaging` cũng chạy hai Socket.IO client qua mạng loopback và gọi các API thật. Để chạy cùng bộ test với tiến trình PostgreSQL riêng, dùng:

```powershell
$env:N2_TEST_POSTGRES='1'
npm.cmd --prefix server/src/messaging test
Remove-Item Env:N2_TEST_POSTGRES
```

## Ghép vào server của N1

1. Áp dụng ba migration ở `server/migrations/messaging` bằng migration runner chung, sau các migration domain trong `dependsOn`. DB cần các bảng domain.users, domain.conversations và domain.polls có khóa id UUID.
2. Import `createMessagingHost` từ `server/src/messaging/index.mjs`. Truyền Fastify instance chung trước khi listen, sau khi đã đăng ký các module khác. Truyền `postgres(pool)` từ `db.mjs` và các adapter trong `ports.ts`. Factory trả app, io, tx và ports.
3. N1 cung cấp xác thực, quyền, chính sách cuộc gọi, trạng thái phiên, danh sách thành viên và tùy chọn mute. Domain gọi MessageCommands trong cùng transaction tạo poll. Tx cần query và afterCommit. Khi thu hồi quyền, gọi revokeConversationAccess hoặc revokeSession. Khi gửi call.invited/call.updated hãy cung cấp đối tượng nhận phù hợp. Gọi CallPush(userId, type, callId, conversationId) sau commit để gửi thông báo cuộc gọi.
4. Inject `firebaseSender(projectId, getAccessToken)` từ `server/src/push/delivery.mjs` làm hàm send. Token OAuth phải do môi trường server cấp. Demo dùng bộ thu push trong RAM. Dùng các adapter thật khi tích hợp.
5. Dùng OpenAPI ở `contracts/messaging/openapi.json`, schema event ở `events.json`, mẫu HTTP/socket ở `contracts/fixtures/messaging`. Thay đổi schema trong `scripts/contracts/spec.mjs`, chạy `node scripts/contracts/generate.mjs`, cập nhật fixture và test. CI ở `.github/workflows/contracts.yml`. Package npm độc lập nằm trong thư mục N2 để N1 có thể đăng ký script trong package dùng chung sau này.

## Điểm ghép Android

**Hiện trạng tích hợp (12/12/2026):** APK chính chạy `ProductionApplication`, session mã hóa, HTTP/Socket.IO tới backend tích hợp N1 + N2; Room v2 chỉ giữ profile/quan hệ, không phải transport chat. Hướng dẫn hiện hành nằm ở [README gốc](../../README.md), [ARCHITECTURE](../ARCHITECTURE.md), [PUSH](../../server/PUSH.md), [CHECKS](../../server/CHECKS.md) và [RUNTIME](../../server/RUNTIME.md). Các bước demo phía trên giữ nguyên làm snapshot lịch sử; token `alice`/`bob`/`outsider` là fixture local, tuyệt đối không dùng cho server thật hoặc APK chính.
