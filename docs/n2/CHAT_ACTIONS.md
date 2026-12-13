# Kiểm tra tương tác và tệp trên màn hình chat

> **Trạng thái: tài liệu demo/lịch sử (snapshot 08/12/2026).** Chỉ áp dụng cho server demo cổng `3102` và tài khoản fixture Alice/Bob; không phải hướng dẫn APK chính. Hướng dẫn hiện hành: [README gốc](../../README.md), [ARCHITECTURE](../ARCHITECTURE.md).

Chạy app debug mới trên hai thiết bị. Bật cả hai thiết bị trước khi chạy server. Nếu server cũ đang chạy, dừng bằng Ctrl+C rồi khởi động lại.

```powershell
npm.cmd --prefix server/src/messaging run demo:android
```

Chọn Alice trên một máy và Bob trên máy còn lại, cùng địa chỉ `http://127.0.0.1:3102`. Chờ Đã kết nối.

## Menu tin nhắn

Nhấn giữ tin còn hiệu lực để mở menu.

- Trả lời sẽ đưa nội dung được trích vào trên ô soạn. Bấm vùng trích dẫn để bỏ trả lời.
- Sao chép đưa nội dung vào clipboard của thiết bị.
- Biểu cảm cho phép chọn một trong sáu loại hoặc gỡ biểu cảm của mình. Hai thiết bị cùng thấy số lượng, dấu ✓ là biểu cảm của người đang xem. Giao diện hiển thị biểu tượng emoji thay cho khóa API.
- Ghim và Bỏ ghim thay đổi trạng thái chung của tin.
- Chuyển tiếp vào hội thoại này tạo bản sao trong hội thoại thử nghiệm hiện tại. Luồng chọn hội thoại khác cần ghép bộ chọn hội thoại của N4.
- Thu hồi chỉ xuất hiện cho tin của mình. Khi tin gốc bị thu hồi, bản chuyển tiếp vẫn tồn tại, phần trích dẫn trả lời hiển thị Tin nhắn đã thu hồi.

Nút Tìm tin gọi API tìm kiếm của server, lấy được cả tin ngoài các trang lịch sử đã tải. Nút Tin ghim mở danh sách ghim. Nút Tin cũ hơn tải trang kế tiếp trong chế độ đang mở. Bấm Về chat để quay lại lịch sử. Xem kết quả tìm kiếm hoặc danh sách ghim không tự đánh dấu đã đọc.

## Gửi và lưu file

Bấm Tệp để chọn một tệp bằng bộ chọn Android. Các loại được hỗ trợ gồm JPEG, PNG, PDF, TXT, DOCX, XLSX, PPTX và ZIP, tối đa 10 MiB mỗi file. Màn hình hiện tại gửi một file mỗi lần, API hỗ trợ tối đa năm file trong một tin.

Có phần trăm tải lên và tải xuống. Chọn file từ Downloads hoặc dịch vụ tài liệu có trên thiết bị. Nhấn vào tin file để chọn Lưu tệp, sau đó chọn nơi lưu trong giao diện hệ thống. Không cần quyền truy cập toàn bộ bộ nhớ.

Lượt gửi chưa xác nhận được lưu riêng theo địa chỉ server, tài khoản và hội thoại. Khi Android đóng tiến trình, mở lại app, chọn cùng tài khoản và bấm Kết nối để khôi phục lượt gửi lại. Gửi lại sử dụng cùng clientMessageId và attachmentId đã upload, tránh tạo tin trùng nếu lần trước timeout sau khi server đã lưu. Với lỗi không thể sửa bằng thử lại, nút Bỏ cho phép bỏ lượt gửi lại sau khi đọc thông báo kiểm tra lịch sử. File tải chưa đủ hoặc bị từ chối quyền sẽ báo lỗi. Chọn Lưu tệp lần nữa để tải lại. Sau thu hồi, người khác không tải được file qua tin đã thu hồi. File có bản chuyển tiếp còn hiệu lực vẫn được tải qua quyền của bản chuyển tiếp.

## Kiểm tra tự động

Mở emulator, chạy demo ở cổng 3199 bằng biến môi trường PORT rồi chạy:

```powershell
.\gradlew.bat :app:connectedDebugAndroidTest :app:testDebugUnitTest '-Pandroid.testInstrumentationRunnerArguments.class=com.example.androidmessageapp.ServerChatIntegrationTest,com.example.androidmessageapp.ServerMessageActionsTest'
```

Các bài kiểm tra bao gồm gửi nhận và retry, tạo lại Activity, khôi phục lượt gửi đã lưu theo tài khoản mà không nhân đôi tin trên server, menu biểu cảm/ghim/tìm kiếm, reply và forward, upload/download qua ContentResolver và mất quyền tải sau thu hồi. Dữ liệu và token Alice/Bob chỉ thuộc demo, không dùng cho APK chính. APK chính đã có đăng nhập/session, danh sách hội thoại, chat, bình chọn và cuộc gọi qua graph production; xem [README gốc](../../README.md) và [ARCHITECTURE](../ARCHITECTURE.md).
