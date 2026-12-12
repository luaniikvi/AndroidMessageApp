# Kết quả đo tải — SMOKE 5 phút (12/12 đêm)

Chạy `node --import tsx tests/load/harness.ts` với `LOAD_DURATION_SECONDS=300` trên PostgreSQL test
riêng (`chianv-test-pg`, cổng 56359). Harness tự gắn nhãn **SMOKE** — đây **không** phải claim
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
docker run -d --name chianv-test-pg -e POSTGRES_PASSWORD=testpass `
  -e POSTGRES_DB=chianv_n1_test -p 127.0.0.1:56359:5432 postgres:16-alpine

# 2. URL test (gitignored)
cd server
$env:TEST_DATABASE_URL = 'postgresql://postgres:testpass@127.0.0.1:56359/chianv_n1_test'
$env:LOAD_DURATION_SECONDS = '1800'    # 30 phút cho DONE-05 đầy đủ
node --import tsx tests/load/harness.ts
```

`LOAD_DURATION_SECONDS < 1800` luôn bị gắn nhãn SMOKE; kết quả smoke không dùng để đóng DONE-05.

## Còn thiếu để đóng DONE-05

- Chạy đủ **30 phút** (`LOAD_DURATION_SECONDS=1800`) và lưu log kèm.
- Ghi phần cứng/mạng của máy đo (CPU/RAM/Wi-Fi); harness đã in `rssMb`/`dbSizeMb`.
- Nếu muốn số sát triển khai: đo trên backend ngoài tiến trình thay vì in-process.
