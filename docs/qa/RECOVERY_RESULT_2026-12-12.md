# Phục hồi tự động — 20 chu kỳ (DONE-04 một phần)

## Kết quả 12/12 đêm

`ops/recovery-cycles.mjs --cycles 20` trên server triển khai (cổng 3101, PostgreSQL thật):

| Chỉ số | Kết quả | Ngưỡng DONE-04 |
| --- | --- | --- |
| Chu kỳ mất/kết nối lại WebSocket | **20/20 phục hồi** | ≥20 ✅ |
| Thời gian reconnect mỗi chu kỳ | **0.2–0.5 s** | ≤30 s ✅ |
| Dữ liệu gửi trong lúc mất kết nối | 3 lượt ghi, **3 lượt đọc lại được** | không mất ✅ |
| Socket events | connects=24, disconnects=23 | — |

`RESULT recovery=ok cycles_recovered=20/20 outage_written=3 outage_visible=3`

## Cách chạy

```powershell
node ops\recovery-cycles.mjs --cycles 20
# API_BASE mặc định http://127.0.0.1:3101
```

Script tạo 2 tài khoản mới, mở WebSocket `/v1`, rồi với mỗi chu kỳ gọi `engine.close()` (giống lúc OS
cắt mạng) và đo thời gian client tự nối lại. Sau các chu kỳ, nó gửi tin khi socket đang đứt và đọc lại
qua HTTP để chứng minh dữ liệu không mất.

Đã chạy thêm bản 5 chu kỳ trước đó, kết quả tương tự (0.3–0.5 s).

## Bổ sung: backend restart

`ops/reconnect-check.mjs` (RT-07) restart **thật** backend trong khi socket mở:

| Chỉ số | Kết quả |
| --- | --- |
| Phục hồi sau restart | **4 s** (ngưỡng 30 s) |
| Subscribe lại room | 2/2 lần (trước và sau restart) |
| Tin nhắn sau restart tới peer | **có** (`delivered=true`) |

## Còn thiếu để đóng DONE-04

- **10 lần force-stop app trên điện thoại thật** rồi mở lại — cần máy thật, emulator không tính.
- **10 lần backend/connector restart trên staging** (đã làm 1 lần; cần 10 để đủ mẫu).
- **Hai kỳ JWT expiry** trên app thật (access token 15 phút) — harness đã chứng minh refresh hoạt
  động khi chạy 30 phút, nhưng cần một lần quan sát trên thiết bị.
