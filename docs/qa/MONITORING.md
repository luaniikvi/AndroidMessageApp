# Giám sát ngoài host bằng UptimeRobot (OPS-04, SRV-09)

Máy chủ hiện tại là PC cá nhân + tunnel Cloudflare, nên giám sát **phải** nằm ngoài máy đó: nếu máy
tắt điện thì mọi thứ tự giám sát tại chỗ cũng tắt theo.

## 1. Tài khoản và gói

Dùng gói **Free**: 50 monitor, kiểm tra mỗi **5 phút**, cảnh báo email. Đủ cho baseline “phát hiện dịch
vụ down trong ≤ 5 phút” của `OPS-04`.

## 2. Tạo monitor (làm một lần trên web)

1. Đăng ký tại <https://uptimerobot.com> bằng email sẽ nhận cảnh báo.
2. **Add New Monitor** và tạo 3 monitor dưới đây.

| # | Type | Friendly name | URL | Interval | Alert |
| --- | --- | --- | --- | --- | --- |
| 1 | HTTPS | `msg health` | `https://luaniikvi.online/health` | 5 min | email |
| 2 | HTTPS | `msg ready` | `https://luaniikvi.online/ready` | 5 min | email |
| 3 | Keyword | `msg ready db` | `https://luaniikvi.online/ready` | 5 min | email |

Monitor 3 dùng **keyword** `"database":"connected"` (không phân biệt hoa thường) để bắt trường hợp
server còn sống nhưng mất PostgreSQL — `/ready` trả 200 kèm `database:down` cũng là sự cố.

Thiết lập thêm:

- **Alert contacts**: email của người trực; bật “Send when down” và “Send when back up”.
- **Response time** cảnh báo phụ nếu p95 vượt 2000 ms (mục `DONE-05` dùng ngưỡng này).

## 3. Kiểm tra cảnh báo thật (bắt buộc cho OPS-04)

Không tính “đã tạo monitor” là đã có cảnh báo. Làm một lần có kiểm soát:

```powershell
# 1. Dừng backend để UptimeRobot bắt đầu báo DOWN
.\ops\stop-server.ps1
# 2. Ghi lại giờ, chờ email cảnh báo (tối đa ~5–6 phút)
# 3. Bật lại và chờ email "back up"
.\ops\start-server.ps1 -Background
```

Ghi vào bảng dưới (đây là bằng chứng `OPS-04`):

| Sự kiện | Thời điểm (UTC) | Ghi chú |
| --- | --- | --- |
| Dừng backend | **22:27:21** | `stop-server.ps1` → PID 28536 stopped |
| Local `/health` mất kết nối | 22:27:22 | xác nhận DOWN thật |
| Public `luaniikvi.online/health` | 22:27:23 | **502** từ Cloudflare (tunnel còn sống, backend chết) |
| **Chờ email DOWN** | 22:27:21 → 22:32:36 | **5 phút 15 giây** — đúng chu kỳ 5 phút của gói Free |
| Bật lại backend | **22:32:49** | `start-server.ps1` → PID 5652 |
| Local `/health` + `/ready` | 22:33:05 | `health=ok ready=connected` |
| Public `/ready` | 22:33:06 | `database=connected` |

**Trạng thái:** 3 monitor đã tạo và xanh 100% trước khi thử. Việc **xác nhận email DOWN/UP thực sự
tới hộp thư** phụ thuộc hộp thư của người trực (tôi không đọc được hộp thư của bạn); mốc thời gian
ở trên cho phép bạn đối chiếu email trong hộp thư và tick hoàn tất.

## 4. Giới hạn cần nói rõ

- Gói Free kiểm tra mỗi 5 phút: sự cố ngắn hơn 5 phút có thể không bắt được.
- UptimeRobot chỉ thấy những gì đi qua tunnel công khai; nó **không** thấy PostgreSQL, worker push hay
  disk của máy. Ba mục đó cần thêm kiểm tra phía server:

```powershell
# Chạy tay hoặc đặt Task Scheduler mỗi 15 phút
node ops\env-audit.mjs                 # secret/cấu hình còn đúng
docker ps --filter name=android-app-server         # postgres + turn còn chạy
```

- Khi mất điện cả PC: monitor báo DOWN, nhưng người trực phải có cách bật lại máy (xem `OPS-02`).
