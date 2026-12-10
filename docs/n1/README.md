# Bàn giao N1 — Mốc 0

Đây là nền tảng server và contract/stub N1, **chưa phải ứng dụng nhắn tin hoàn chỉnh**. `baseline-v1` chưa có trên main nên dừng trước Mốc 1. Android hiện có ở root được giữ nguyên. Ba tài liệu đầu vào trong `input/` chỉ đọc, không được đưa vào commit.

## Thứ tự đọc

1. `IMPLEMENTATION_PLAN.md`: phạm vi, dependency, checklist và ranh giới mốc.
2. `ARCHITECTURE.md`: luồng HTTP và composition root; mở `server/src/bootstrap/app.ts` song song.
3. `DATABASE.md`: ERD; đọc bốn thư mục `server/migrations/domain/` rồi `server/src/foundation/migrations.ts`.
4. `API_GUIDE.md`: phân biệt contract response với response stub; xem `contracts/domain/openapi.json` và fixture HTTP.
5. `TEST_GUIDE.md`: khởi động DB riêng, chạy test, migrate/seed và server.
6. `INTEGRATION_GUIDE.md` và `INTEGRATION_REQUESTS.md`: điểm ghép N2/Android, những gì nhóm phải review.
7. `IMPLEMENTATION_REPORT.md`: kết quả thực tế, giới hạn bằng chứng, commit và push.

Đường dẫn trong tài liệu tính từ repository root. Source dùng tên tiếng Anh; comment giải thích transaction/security bằng tiếng Việt. Không có controller/service đăng nhập hoặc tạo nhóm giả: các module hiện export factory stub, cùng dùng `server/src/domain/stub.ts` để trả 503 rõ ràng.

## Điểm bắt đầu trong source

`bootstrap/main.ts` đọc config, kết nối PostgreSQL và listen 3101. `bootstrap/app.ts` ghép DB, auth, AccessPort, schema, module domain và factory N2. `foundation/http.ts` xử lý auth/error envelope; `foundation/auth.ts` kiểm tra JWT lẫn trạng thái session DB. `domain/access/service.ts` là policy thực, gọi `repository.ts` bằng SQL có tham số. `foundation/db.ts` cung cấp Tx/afterCommit cho cả N1 và N2.

Test host độc lập ở `server/tests/domain/test-host.ts`; fake N2 chỉ nằm trong `server/tests/domain/fake-ports.ts`. Bootstrap server bình thường không tự chọn fake. Tích hợp thật còn cần N2 và các demo Android của N3–N5, sau đó nhóm chốt baseline/tag.
