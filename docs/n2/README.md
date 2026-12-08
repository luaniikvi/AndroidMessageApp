# Backend nhắn tin của người 2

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

Ứng dụng hiện dùng repository Room. N5 nối HTTP và Socket.IO, N3 dùng API thiết bị để đăng ký token FCM, N4 đọc summary qua API hội thoại của N1. Địa chỉ host máy phát triển từ Android Emulator thông thường là `10.0.2.2:3102`. Các token demo chỉ dùng với host thử nghiệm. Khi nghiệm thu thiết bị, kiểm tra FCM thật với cấu hình Firebase của nhóm và gọi giữa hai thiết bị có TURN.
