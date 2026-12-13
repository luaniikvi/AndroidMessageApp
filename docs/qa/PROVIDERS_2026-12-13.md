# Provider thật — trạng thái 13/12 (PUSH-02, MAIL-02, OPS-04)

## 1. FCM — **hoạt động, đã xác minh**

| Bước | Kết quả |
| --- | --- |
| Service account | `ops/fcm-service-account.json` (project `android-app-5717f`, type `service_account`, 2391 B) — gitignored |
| OAuth token mint | `ops/fcm-probe.mjs` → `token ok len=1024 minted_in=236ms` |
| FCM v1 auth | Gửi tới `messages:send` với token giả → `400 INVALID_ARGUMENT` (**auth đúng**, chỉ token thiết bị sai) |
| Server ở chế độ thật | boot log `{"pushProvider":"fcm"}` |
| Token chết được dọn | `ops/fcm-outbox-check.mjs` → device row bị xoá, outbox `delivered` (không retry vô hạn) |

**Kết luận:** đường gửi FCM phía server đã thông. Còn thiếu **một thiết bị Android có Google Play
services** để chứng minh thông báo hiện trên máy (PUSH-03…07) — emulator không có GMS.

## 2. Mailjet — **auth OK, chặn ở sender chưa xác minh**

| Bước | Kết quả |
| --- | --- |
| SMTP auth | `ops/smtp-probe.mjs` → `235 2.7.0 Authentication successful` |
| Adapter gửi thật (gọi trực tiếp) | `ops/reset-delivery-probe.mjs` → `RESULT delivered=3734ms` |
| Luồng API reset | `ops/reset-flow-check.mjs` → **3/3** (account, neutral response, accepted) |
| Trả lời trung tính | email tồn tại/không tồn tại đều `{"data":{"accepted":true}}` — chỉ khác `requestId` |
| **Mailjet message log** | `0` message được nhận |

**Nguyên nhân gốc tìm được bằng Mailjet API:**

```
GET /v3/REST/sender  →  email=no-reply@luaniikvi.online  status=Inactive  is_default=False
```

Sender `no-reply@luaniikvi.online` chưa được xác minh nên Mailjet không nhận thư. Cần một trong hai:

1. **Verify domain** `luaniikvi.online` trong Mailjet (thêm SPF + DKIM DNS record), hoặc
2. Thêm và xác minh **địa chỉ gửi lẻ** (Mailjet gửi email xác nhận tới hộp thư đó).

Sau khi sender `Active`, chạy lại để có bằng chứng email thật:

```powershell
node ops\reset-flow-check.mjs <email-thật-của-bạn>
# rồi kiểm hộp thư + GET /v3/REST/message
```

## 3. Giám sát ngoài host — **3 monitor đã tạo (OPS-04)**

| Monitor | Loại | Chu kỳ | Trạng thái |
| --- | --- | --- | --- |
| `msg health` | HTTPS `/health` | 5 phút | Up 12m05s, 100% |
| `msg ready` | HTTPS `/ready` | 5 phút | Up 7m29s, 100% |
| `msg ready db` | Keyword `/ready` | 5 phút | Up 2m25s, 100% |

Đã đạt baseline "phát hiện dịch vụ down trong ≤5 phút". **Còn thiếu** để đóng OPS-04: một lần **thử
cảnh báo thật** (dừng backend, xác nhận email DOWN tới, bật lại, xác nhận email UP) và ghi vào bảng
trong `docs/qa/MONITORING.md` §3.

## 4. Ghi chú vận hành

- Secret chỉ trong `ops/.env`; mẫu công khai `ops/.env.example`.
- `ops/env-audit.mjs` xác nhận không có placeholder và secret đủ dài.
- Lỗi provider không làm mất tin nhắn: `ops/provider-failure-check.mjs` 6/6.
- Nếu `AFTER_COMMIT_FAILED` xuất hiện trong log, giờ có `detail` đã redact để chẩn đoán nhanh.
