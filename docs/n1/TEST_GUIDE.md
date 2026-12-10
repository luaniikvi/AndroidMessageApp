# Tự cài đặt và kiểm thử N1

## Môi trường

Node 24.17.0, npm, Docker Desktop Linux engine; CLI psql không bắt buộc. Từ repository root copy `infra/n1.env.example` thành `infra/n1.local.env`, thay password và ACCESS_TOKEN_SECRET bằng giá trị random local. Không commit env. Lượt triển khai đã thêm exclude cục bộ cho node_modules/dist/env/TURN config; trên clone mới thêm các pattern tương ứng vào file mà `git rev-parse --git-path info/exclude` trả về, trước khi tạo env/install. Chưa sửa .gitignore của N4.

```powershell
docker compose --env-file infra/n1.local.env -f infra/compose.yml up -d postgres
Set-Location server
npm ci
# Chỉ đọc file env tự tạo, không tải file env lạ và không in biến secret.
Get-Content ../infra/n1.local.env | ForEach-Object {
  $pair = $_ -split '=', 2
  if ($pair.Length -eq 2 -and -not $pair[0].StartsWith('#')) {
    [Environment]::SetEnvironmentVariable($pair[0], $pair[1], 'Process')
  }
}
npm run db:migrate
$env:DEMO_PASSWORD = 'LocalDemoOnly-ChangeMe'
npm run db:seed
npm run dev
```

Dev DB riêng ở 127.0.0.1:54311. Compose init chỉ tạo DB test khi volume N1 mới. Không xóa volume đang có dữ liệu. Server listen 127.0.0.1:3101 nếu chạy ngoài container. Production luôn cần secret thật từ environment; `npm run build` rồi `npm start` dùng output ở dist/server/src/bootstrap/main.js. Không commit dist.

## Các check

Chạy trong `server/`, import env local ở trên trước các test PostgreSQL:

```powershell
npm run lint
npm run typecheck
npm run test:domain
npm run test:integration
npm run test:migrations
npm run build
```

Không có TEST_DATABASE_URL thì DB test fail với BLOCKED, không skip/pass giả. URL test phải chỉ tới chianv_n1_test, user cần CREATEDB trên PostgreSQL riêng. Test tạo/xóa đúng DB tạm tên xác định, không reset dev/test gốc. Không dùng account DB nhóm cho test này.

| File test trong server/tests/domain | Bằng chứng |
|---|---|
| foundation.unit.test.ts | Config, password/token hash, JWT/session fake, commit/rollback/afterCommit, dependency graph, ownership deny |
| contracts.unit.test.ts | 46 endpoint request/schema/fixture; success example validate; provider stub 503/401; field validation; rate limit; call stub từ chối |
| ports.unit.test.ts | Fake N2 chỉ dùng trong test; cùng Tx/afterCommit, attachment deny, summary rỗng; factory DI/close |
| postgres.integration.test.ts | PostgreSQL thật: JWT session revoke; outsider; role; block READ/SEND/PIN; privacy; rời nhóm; transaction callback |
| migrations.database.test.ts | DB rỗng, runner đồng thời; checksum; rollback DDL; unique DIRECT/friend/vote/lock; FK/check; upgrade từ Git main |

56 unit/provider/fake tests không phải 56 chức năng nghiệp vụ đã hoàn thành. Test integration thật ở đây là foundation + domain AccessPort với PostgreSQL, chưa ghép implementation N2. Constraint busy lock pass chưa chứng minh lifecycle calls, timeout hoặc Internet media đã chạy.

## Docker server

Từ root sau khi migrate DB:

```powershell
docker compose --env-file infra/n1.local.env -f infra/compose.yml --profile server up -d --build server
Invoke-RestMethod http://127.0.0.1:3101/health
Invoke-RestMethod http://127.0.0.1:3101/ready
# Migration CLI trong production image (không cần tsx):
docker compose --env-file infra/n1.local.env -f infra/compose.yml exec -T server node dist/scripts/db/migrate.js
# Dừng server nếu muốn dùng npm run dev cùng port:
docker compose --env-file infra/n1.local.env -f infra/compose.yml stop server
```

Không chạy hai process cùng port 3101. Health là liveness; ready truy vấn DB nhưng chưa bảo đảm mọi feature N2 sẵn sàng. Migration chạy riêng, không tự chạy khi server startup. TURN xem `infra/turn/README.md`; chưa triển khai VPS/certificate hoặc test hai thiết bị.

## Checks cần N2/nhóm

`test:messaging`, `test:smoke`, `contracts:check`, `contracts:mock` đã đăng ký; implementation N2 chưa có nên hiện fail module/file missing. Không chỉnh script thành echo thành công. CI server chạy N1 trước rồi chạy test:messaging/contracts:check và sẽ chưa xanh toàn nhóm. Ownership PR thiếu rules ở base sẽ fail OWNERSHIP_BOOTSTRAP_REQUIRED. Unit test checker dùng rules giả không thay thế check ownership thực trên base main. Android/device/calls Internet chưa chạy trong phạm vi Mốc 0 N1.
