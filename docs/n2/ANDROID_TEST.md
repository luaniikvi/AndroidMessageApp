# Chat Android kết nối backend N2

> **Trạng thái: tài liệu demo/lịch sử (snapshot 08/12/2026).** Các bước dưới dùng server demo cổng `3102`, tài khoản Alice/Bob và transport debug; không phải hướng dẫn nghiệm thu APK chính. APK chính đi qua backend tích hợp N1 + N2 và session production. Xem [README gốc](../../README.md) và [ARCHITECTURE](../ARCHITECTURE.md).

## Chạy trên emulator hoặc điện thoại USB

Mở AndroidMessageApp trong Android Studio và chạy build variant debug bằng nút Run. Khi thiết bị đã mở, chạy lệnh sau tại Terminal của dự án.

```powershell
npm.cmd --prefix server/src/messaging run demo:android
```

Lệnh tự thiết lập adb reverse cho các emulator/điện thoại đang kết nối, sau đó bật server demo ở cổng 3102. Nếu cổng đã được dùng bởi demo trước, tắt demo trước bằng Ctrl+C. Khi mở thêm thiết bị, chạy lại lệnh để nối thiết bị mới.

Tại màn hình đăng nhập, bấm **Thử chat với server**. Giữ địa chỉ `http://127.0.0.1:3102`, chọn Alice và bấm Kết nối. Trên thiết bị thứ hai chọn Bob với cùng địa chỉ. Gửi tin hai chiều và kiểm tra trạng thái Đã xem khi bên kia nhìn thấy tin.

Nhấn giữ tin mình gửi để thu hồi. Bấm Tin cũ hơn để lấy trang trước. Khi gửi lỗi, nút Gửi lại dùng cùng mã tin để tránh trùng. Nháp được lưu riêng theo Alice và Bob. Khi quay lại màn hình hoặc socket kết nối lại, app tải bù lịch sử. App chỉ gửi read receipt khi màn hình chat đang mở và tin nằm trong vùng nhìn thấy.

Nếu chạy server bằng lệnh demo thông thường, tự thiết lập adb reverse trước. Thêm `-s SERIAL` khi chọn một thiết bị cụ thể.

```powershell
& "$env:LOCALAPPDATA/Android/Sdk/platform-tools/adb.exe" reverse tcp:3102 tcp:3102
```

Địa chỉ emulator `10.0.2.2` bị timeout trên máy phát triển này. Kết nối qua `adb reverse` đã được kiểm tra trên emulator Android 17.

## Kiểm thử thiết bị

Mở emulator, rồi chạy ở Terminal riêng.

```powershell
$env:PORT='3199'
npm.cmd --prefix server/src/messaging run demo:android
```

Chạy test ở Terminal khác.

```powershell
.\gradlew.bat :app:connectedDebugAndroidTest '-Pandroid.testInstrumentationRunnerArguments.class=com.example.androidmessageapp.ServerChatIntegrationTest'
```

Hai bài test dùng repository Android thật để gửi/nhận socket và retry, rồi dùng Espresso để kiểm tra kết nối, gửi từ màn hình và tạo lại Activity sau khi thay đổi cấu hình.

## Phạm vi đã ghép

Màn hình nằm trong source set debug, dùng Java/XML/MVVM và Repository HTTP/Socket.IO. Tác vụ HTTP chạy ngoài main thread. Socket tách theo tài khoản, gỡ listener khi màn hình dừng và đăng ký lại room khi reconnect. Client theo [hướng dẫn auth của Socket.IO Java](https://socketio.github.io/socket.io-client-java/initialization.html).

Tài khoản Alice/Bob và hội thoại mẫu chỉ thuộc demo N2; không dùng làm credential cho APK chính. Snapshot này mô tả màn chat debug trước tích hợp; APK chính đã có đăng nhập/session, danh sách hội thoại và chat qua graph production. Xem [README gốc](../../README.md) và [ARCHITECTURE](../ARCHITECTURE.md). Màn hình này có tin văn bản, lịch sử, trả lời, thu hồi, biểu cảm, ghim, tìm kiếm, chuyển tiếp trong cùng hội thoại và gửi/lưu file. Xem [hướng dẫn tương tác và tệp](CHAT_ACTIONS.md). Giao diện cuộc gọi cần ghép phần calls của N4. Dữ liệu demo mất khi server dừng.

APK ở `app/build/outputs/apk/debug/app-debug.apk`.
