# Backup drill — RPO/RTO đo được (OPS-03, SRV-06)

## Kết quả 12/12 đêm

Chạy `node ops/backup-drill.mjs` trên DB triển khai `messaging_dev` (container
`android-app-server-postgres`), restore vào **DB riêng** `messaging_restore_check`.

| Pha | Thời gian đo |
| --- | --- |
| `pg_dump -Fc` (custom format) | ~0.6 s |
| `pg_restore` vào DB mới | **1.8 s** |
| tổng (backup + restore + verify) | **2.9 s** |
| **RTO đo được** | **0.05 phút** (ngưỡng ≤60 phút ✅) |

Dump: **178.122 bytes**, sha256 `273de14048cb7418…`.

## Kiểm toàn vẹn sau restore

| Bảng | Số dòng | Checksum |
| --- | --- | --- |
| `domain.users` | 72 | khớp |
| `domain.conversations` | 32 | khớp |
| `messaging.messages` | 265 | khớp (id + text) |
| `messaging.attachments` | 3 | khớp |
| `messaging.push_outbox` | 271 | khớp |

Checksum là `md5(string_agg(md5(col), '' ORDER BY t))` — độc lập thứ tự dòng, nên khớp nghĩa là
**nội dung giống hệt**, không chỉ cùng số dòng. Attachment được kiểm cùng bảng vì byte file nằm trong
PostgreSQL (SRV-06).

## Cách chạy

```powershell
node ops\backup-drill.mjs
# biến môi trường tuỳ chọn:
#   SOURCE_DB, TARGET_DB, PG_CONTAINER, DUMP_FILE
```

## Bài học kỹ thuật (đã sửa trong script)

- **Không pipe dump nhị phân qua PowerShell**: `pg_dump -Fc` ghi ra stdout rồi chuyển qua ranh giới
  tiến trình Windows làm hỏng file (`could not read from input file: end of file`). Script dump **trong
  container** rồi `docker cp` ra ngoài; restore cũng `docker cp` vào rồi chạy server-side.
- `CREATE DATABASE` không trả tuple, không dùng `-At`.
- Bảng hội thoại là `domain.conversations` (không phải `messaging.`).

## RPO

Chính sách baseline: dump hằng ngày → **RPO ≤ 24 giờ**. Đây là mức mất dữ liệu tối đa khi **mất cả
ổ**, khác với sự cố tiến trình/mạng khi volume còn nguyên (mất 0). Muốn RPO thấp hơn phải bật WAL
archiving / backup liên tục — chưa làm.

## Còn mở

- Backup **ngoài host** (hiện dump nằm cùng máy) và lịch chạy 7 bản/ngày.
- Mã hóa file dump và giới hạn quyền đọc.
- Đo lại RTO khi restore lên máy khác (hiện đo trên cùng máy, cùng Docker).
