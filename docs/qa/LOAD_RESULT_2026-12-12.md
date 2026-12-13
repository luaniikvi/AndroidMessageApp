# Load harness — kết quả DONE-05 (30 phút)

## Kết quả: **PASS**

`node --import tsx tests/load/harness.ts` với `LOAD_DURATION_SECONDS=1800`, PostgreSQL test riêng.
Harness tự gắn nhãn **MEASURED_30M** và tự kết luận `pass: true`.

| Chỉ số | Giá trị | Ngưỡng DONE-05 | Đạt |
| --- | --- | --- | --- |
| user / socket | **10 / 20** | 10 / 20 | ✅ |
| message seed | **10.000** | ≥10.000 | ✅ |
| một hội thoại ≥1.000 tin | có (10 trang × 100) | ≥1.000 | ✅ |
| thời lượng đo | **1800 s** | ≥1800 s | ✅ |
| **API p95** | **163 ms** | ≤2000 ms | ✅ |
| **peer send-to-visible p95** | **49 ms** | ≤3000 ms | ✅ |
| logical sends | **5.990** | — | — |
| receipt events | 7.198 | — | — |
| **tỉ lệ lỗi** | **1 / 5.990 = 0.017%** | <1% | ✅ |
| **429** | **0** | 0 | ✅ |
| sockets cuối kỳ | 20/20 | — | ✅ |
| receipt quiesce | 4.2 s | phải dừng | ✅ |
| RSS | 134 → 211 MB | — | ghi nhận |
| heapUsed | 31 → 36 MB | — | ghi nhận |
| DB size | 18.4 → 20.9 MB | — | ghi nhận |
| pool | total 2 / idle 2 / waiting 0 | — | ✅ |

Lỗi duy nhất là `loop_error:Error` (1 lần) — không phải 5xx từ server (`serverErrorCodes: {}` rỗng),
không phải 401, không phải timeout.

## Bốn lần chạy và những gì học được

| Lần | Kết quả | Nguyên nhân | Sửa |
| --- | --- | --- | --- |
| 1 | crash phút 29 | `history status 401` — token 15 phút hết hạn | refresh trong `page()` |
| 2 | 57.3% lỗi | send/receipt/me vẫn 401 | refresh ở **mọi** request |
| 3 | 19.8% lỗi | socket chết khi token hết hạn → `typing_timeout`, `peer_visible_timeout` | thay connection mới sau refresh |
| 4 | **PASS** | — | — |

Điểm quan trọng: app Android **đã** làm đúng cả hai điều này. `SocketIoConnection` ghi rõ "session
owner closes and replaces it when credentials rotate", và `SessionStore` refresh trước khi gọi. Harness
chỉ thiếu bản sao của hành vi đó; server không có lỗi.

## Cách chạy lại

```powershell
docker run -d --name android-app-server-test-pg -e POSTGRES_PASSWORD=testpass `
  -e POSTGRES_DB=messaging_test -p 127.0.0.1:56359:5432 postgres:16-alpine
cd server
$env:TEST_DATABASE_URL = 'postgresql://postgres:testpass@127.0.0.1:56359/messaging_test'
$env:LOAD_DURATION_SECONDS = '1800'
node --import tsx tests/load/harness.ts
```

## Giới hạn (không over-claim)

- Một backend **in-process**, một máy, mạng loopback — không phải 10 người thật qua Internet.
- Chưa đo qua tunnel công khai (thêm latency Cloudflare).
- Upload/download lớn, cold start và độ trễ provider bị loại khỏi thống kê API nhỏ (theo đúng yêu cầu
  DONE-05).
- DONE-06 (24 giờ, hai máy thật, 20 cuộc gọi) vẫn mở.


## Trạng thái: **chưa đạt** 30 phút, và lý do đã được tìm ra

| Lần | Kết quả | Nguyên nhân |
| --- | --- | --- |
| 1 | crash phút 29 | `history status 401` — access token 15 phút hết hạn, harness không refresh |
| 2 | 57.3% lỗi | chỉ `page()` refresh; send/receipt/me vẫn 401 |
| 3 | 19.8% lỗi | 401 đã **hết**; còn `typing_timeout` 723 + `peer_visible_timeout` 730 do socket chết khi token hết hạn |
| 4 | đang chạy | socket tự thay connection mới sau refresh (như `SocketIoConnection` của app) |

Đây là **giá trị thật của việc đo**: harness liên tục phơi ra những chỗ client thật phải làm mà bản
giả lập thiếu (refresh token, thay connection khi credential xoay). App Android đã có cả hai
(`SocketIoConnection`: "session owner closes and replaces it when credentials rotate").

## Số đo từ lần chạy 30 phút (kể cả khi fail)

Lần 3 (1800 s, 10 user/20 socket, 10.000 message seed):

| Chỉ số | Giá trị | Ngưỡng |
| --- | --- | --- |
| **API p95** | **200 ms** | ≤2000 ms ✅ |
| **peer send-to-visible p95** | **67 ms** | ≤3000 ms ✅ |
| 429 | 0 | 0 ✅ |
| lỗi 5xx server | 0 (mọi lỗi là 401/timeout phía harness) | <1% |
| sockets cuối kỳ | 20/20 | — |
| RSS | 134 → 211 MB | — |
| DB size | 18.4 → 20.9 MB | — |

**p95 latency đạt ngưỡng DONE-05**; chỉ tiêu "error rate <1%" chưa đạt vì lỗi do harness, không do server.

## Kết quả SMOKE 5 phút (tham chiếu)

apiP95 177 ms, peerP95 49 ms, 1.995 sends, 0 lỗi, 0×429 — xem lịch sử commit `25fce02`.

## Cách chạy

```powershell
docker run -d --name android-app-server-test-pg -e POSTGRES_PASSWORD=testpass `
  -e POSTGRES_DB=messaging_test -p 127.0.0.1:56359:5432 postgres:16-alpine
cd server
$env:TEST_DATABASE_URL = 'postgresql://postgres:testpass@127.0.0.1:56359/messaging_test'
$env:LOAD_DURATION_SECONDS = '1800'
node --import tsx tests/load/harness.ts
```

`LOAD_DURATION_SECONDS < 1800` luôn bị gắn nhãn SMOKE.

## Còn thiếu để đóng DONE-05

- Một lần **30 phút pass** (`pass: true`) với error rate <1%.
- Ghi phần cứng/mạng của máy đo.
- Nếu muốn số sát triển khai: đo qua tunnel công khai thay vì in-process.


Chạy `node --import tsx tests/load/harness.ts` với `LOAD_DURATION_SECONDS=300` trên PostgreSQL test
riêng (`android-app-server-test-pg`, cổng 56359). Harness tự gắn nhãn **SMOKE** — đây **không** phải claim
DONE-05 30 phút.

| Chỉ số | Giá trị | Ngưỡng DONE-05 |
| --- | --- | --- |
| user / socket | 10 / 20 | 10 / 20 ✅ |
| message seed | 10.000 | ≥10.000 ✅ |
| logical sends | 1.995 | — |
| **API p95** | **177 ms** | ≤2000 ms ✅ |
| **peer send-to-visible p95** | **49 ms** | ≤3000 ms ✅ |
| lỗi server | 0 | <1% ✅ |
| 429 | 0 | 0 khi tải hợp lệ ✅ |
| reconcile send (retry cùng clientMessageId) | 100 lượt → đúng 1 row/lượt | ✅ |
| history nhiều trang + đọc lại toàn bộ | khớp số DB | ✅ |
| reconnect recovery | pass | ✅ |
| non-member send bị chối | pass | ✅ |

`pass: true` do chính harness kết luận, không phải đánh giá thủ công.

## Cách chạy

```powershell
# 1. PostgreSQL test riêng (không dùng DB triển khai)
docker run -d --name android-app-server-test-pg -e POSTGRES_PASSWORD=testpass `
  -e POSTGRES_DB=messaging_test -p 127.0.0.1:56359:5432 postgres:16-alpine

# 2. URL test (gitignored)
cd server
$env:TEST_DATABASE_URL = 'postgresql://postgres:testpass@127.0.0.1:56359/messaging_test'
$env:LOAD_DURATION_SECONDS = '1800'    # 30 phút cho DONE-05 đầy đủ
node --import tsx tests/load/harness.ts
```

`LOAD_DURATION_SECONDS < 1800` luôn bị gắn nhãn SMOKE; kết quả smoke không dùng để đóng DONE-05.

## Còn thiếu để đóng DONE-05

- Chạy đủ **30 phút** (`LOAD_DURATION_SECONDS=1800`) và lưu log kèm.
- Ghi phần cứng/mạng của máy đo (CPU/RAM/Wi-Fi); harness đã in `rssMb`/`dbSizeMb`.
- Nếu muốn số sát triển khai: đo trên backend ngoài tiến trình thay vì in-process.
