# Chạy và kiểm thử N1 trên Windows

Node24.17.0/npm/Docker Desktop Linux engine; không cần psql. DB dev chianv_n1_dev, test chianv_n1_test; PostgreSQL host54311, server3101. Không reset DB nhóm/xóa volume.

## Chuẩn bị

Clone mới: thêm server/node_modules/, server/dist/, infra/*.local.env, infra/turn/turnserver.local.conf, server/.env vào file mà `git rev-parse --git-path info/exclude` trả về. Không sửa .gitignore N4. Copy infra/n1.env.example thành infra/n1.local.env, thay password/secret local; không commit env.

```powershell
# Mở Docker Desktop/Linux engine trước.
docker info
docker compose --env-file infra/n1.local.env -f infra/compose.yml up -d postgres
Set-Location server
npm ci
Get-Content ../infra/n1.local.env | ForEach-Object {
  $pair = $_ -split '=', 2
  if ($pair.Length -eq 2 -and -not $pair[0].StartsWith('#')) {
    [Environment]::SetEnvironmentVariable($pair[0], $pair[1], 'Process')
  }
}
npm run db:migrate
# Đặt DEMO_PASSWORD local trước seed, không in/commit giá trị thật.
npm run db:seed
```

Seed bốn account @example.invalid, charlie block outsider, DIRECT, nhóm OWNER/ADMIN/MEMBER, poll mẫu. Seed lại không overwrite password; CLI chỉ chấp nhận chianv_n1_dev. Tests tạo DB tạm chianv_n1_test_UUID rồi chỉ drop DB tạm của nó; cần account CREATEDB trên PostgreSQL riêng.

## Hai chế độ server

- Integrated/production: `npm run dev`, hoặc `npm run build` rồi `npm start`. MESSAGING_FACTORY_MODULE trỏ fileURL implementation N2; RESET_DELIVERY_MODULE trỏ createResetDelivery adapter thật. Thiếu N2, dependent writes503 trước mutation; summary/avatar/presence503 qua port. Không fallback fake. TURN_URLS/TURN_SECRET/TURN_TTL_SECONDS cho credential thật.
- Demo độc lập: `npm run demo:n1`. Chỉ DB chianv_n1_dev/test và NODE_ENV khácproduction, log rõ DEMO MODE. PostgreSQL domain/auth thật, fakeN2 rõ ràng; không message/relay/media/email thật. Reset demo không log/trả token; confirm kiểm bằng automated fake delivery tests. Message fake trong RAM mất khi restart; không dùng production.

Chỉ một server port3101. Dừng Docker server cũ để chạy demo, giữ DB:

```powershell
# Root
docker compose --env-file infra/n1.local.env -f infra/compose.yml stop server
# server/
npm run demo:n1
# Ctrl+C dừng dev/demo.
```

## Postman và curl

Import `contracts/domain/postman.json`. Đặt baseUrl=http://127.0.0.1:3101/api/v1 và email/password local; register/login/refresh tự lưu accessToken/refreshToken. Điền peerId/targetUserId/conversationId/groupId/pollId/optionId/callId. Chuyển session để accept/quản trị nhóm; collection không chạy thẳng46requests với một user. {{$guid}} tạo key mới; giữ UUID/body thủ công khi test retry. Không nhúng credential thật.

```powershell
Invoke-RestMethod http://127.0.0.1:3101/health
Invoke-RestMethod http://127.0.0.1:3101/ready
curl.exe http://127.0.0.1:3101/health
```

## Kiểm thử tự động

Trong server/, import env local trước test DB:

```powershell
npm run lint
npm run typecheck
npm run build
npm run test:domain
npm run test:integration
npm run test:migrations
npm run test:smoke:n1
```

smoke:n1 chạy mọi *.integration.test.ts, coverage riêng trong TEMP, yêu cầu đủ46API có success thực và validateDTO; thiếu một API fail. Không thay test:smoke N2. Unit giữ auth/validation/rate/Tx/graph/policy/cursor; PostgreSQL provider bao phủ identity/social/group/poll/security/calls/races. FakeN2 có fail/deny/record/rollback; fake clock kiểm timeout nhanh.

Hiện58 unit/schema/auth subtests,6 PostgreSQL scenarios,3 migration scenarios, smoke46/46. Mỗi scenario gồm nhiều HTTP/assertion; không chứng minh WebRTC. Missing TEST_DATABASE_URL fail BLOCKED, không skip. Upgrade từ Git main thực và D_0001–4 có user/hash/member thật lên D_0005/6.

## Docker server

```powershell
# Root; migrate trước, startup không tự migrate.
docker compose --env-file infra/n1.local.env -f infra/compose.yml --profile server up -d --build server
Invoke-RestMethod http://127.0.0.1:3101/health
Invoke-RestMethod http://127.0.0.1:3101/ready
docker compose --env-file infra/n1.local.env -f infra/compose.yml exec -T server node dist/scripts/db/migrate.js
docker compose --env-file infra/n1.local.env -f infra/compose.yml stop server
```

Production image không có demo/tests. Health là liveness, ready kiểmDB, không thayN2. TURN xem infra/turn/README.md; VPS/cert/public relay/hai thiết bị chưa chạy.

## Lỗi thường gặp

- Docker daemon unavailable: mở Docker Desktop/Linux engine; không xóa volume.
- Port3101 bị dùng: dừng server cũ/service server, giữDB.
- Migration checksum: không sửa migration cũ/xóa ledger; dùng D_0007trở đi qua review.
- 503N2/TURN: kiểm moduleURL/config; chọn demo:n1 có chủ đích, không tắt auth.
- INVALID_CURSOR: cursor5phút gắn actor/query; tải trang đầu lại khi hết hạn.
- ACTIVE hết30s: gateway chưa gọi signalingActivity heartbeat; media không thay heartbeat.
- Candidate N1 hiện có 63 domain unit/provider tests, 6 PostgreSQL integration scenarios, 3 migration scenarios và smoke 46/46. Đây là số test cases, không phải tổng assertion hay coverage statement. Bộ test tích hợp N1+N2 chạy riêng trên PostgreSQL, xem `MERGE_VALIDATION_REPORT.md`. Không test nào chứng minh WebRTC media qua Internet. Thiếu TEST_DATABASE_URL phải fail BLOCKED, không skip. Upgrade từ main và từ D_0001–4 có user/hash/member thật lên D_0005/6.
- CI branch N1 chạy độc lập. Gate tích hợp chạy trên merge-group hoặc sau khi N1 và N2 cùng có mặt trên main; ownership PR vẫn cần rules tin cậy trong base. Báo cáo phân biệt PASS, BLOCKED và NOT RUN; không tắt gate để đổi trạng thái.
