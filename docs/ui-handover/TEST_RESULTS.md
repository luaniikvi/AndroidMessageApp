# Kết quả audit 14–15/12/2026

Working tree trên 92e2cab sau sửa namespace R. [Lệnh tái lập](BUILD_AND_TEST_GUIDE.md).

|Phép kiểm tra|Kết quả|Bằng chứng|
|---|---|---|
|Build, assembleDebug, lintDebug, assembleDebugAndroidTest|PASS|1 phút 47 giây, 1056 task được Gradle báo cáo|
|Unit debug chạy lại bắt buộc|PASS|43 giây, 237 task, 47 suite XML, 443 test, 0 lỗi, 0 fail, 0 skip|
|Lint debug 11 module|PASS|0 error, 60 warning, 3 hint. Baseline 0/60|
|Biên dịch APK test với ChatHostTestRunner|PASS|20 giây|
|AVD API 37|PASS|8/8 trong 39,662 giây, chỉ hai lớp đã chọn|
|Galaxy A56|BLOCKED|ADB chưa thấy máy thật|
|264 ảnh, System, TalkBack, IME, mạng thật, hai máy, cuộc gọi đang chạy|NOT TESTED|Chưa có bằng chứng nghiệm thu|
|git diff --check|FAIL|10 file app có CRLF bị nhận là khoảng trắng. Kiểm tra với core.whitespace=cr-at-eol PASS. Giữ nguyên file đồng đội.|

SHA-256 APK debug của lần chạy này là `0D23FE0E80BDDB4894C31E143B091F5C42387A8BDD07DAAB1A043FE1AC66BAE9`. Không yêu cầu máy khác có cùng khóa debug.

DeviceChatHostAndroidTest chạy 2 ca liên quan tạo lại host, stop, logout, lease và bubble. IdentityRouteAndroidTest chạy 6 ca gồm đo login hai hướng và hai theme, vùng chạm 48dp, mở form, tạo lại không giữ mật khẩu, các route người dùng và hồ sơ khi lỗi kết nối, logout. Chưa chứng minh pane production, dữ liệu thật hoặc độc nhất subscription khi đổi chat.

## Phân tích hồi quy

- Log cũ messy-3a-C thành công. messy-C từng lỗi ID gốc messy_inbox giữa hai hướng. C2 và C-instrumentation đã qua. Hai cảnh báo landscape tăng ở 3B không còn trong báo cáo mới.
- messy-final từng báo 18 lỗi BOM ở Java. Khi chạy audit không còn BOM. messy-final-inst và lần build đầu audit còn lỗi tài nguyên. Bốn tham chiếu drawable và color của ChatMessageAdapter dùng sai R. Đã định danh R của foundation.ui ở hai dòng. Build lại không còn lỗi compile Java hoặc XML. Lần gọi runner đầu thất bại vì PowerShell tách thuộc tính, đã chạy lại với dấu nháy.
- Đếm lại XML cho kết quả 60 warning, hiệu chỉnh số 61 ghi tạm. App 27 và 3 hint, chat 9, device 6, identity 6, n4 2, network 5, ui 4, shell 1. Calls, conversations, contracts và realtime đều 0. So với C2, device giảm 7 xuống 6, chat tăng 8 lên 9. Tổng bằng baseline vẫn có cảnh báo mới Overdraw ở chat_surface.xml dòng 7. Chat còn InflateParams ở ChatSurface.java dòng 105, ButtonOrder dòng 50, ButtonStyle dòng 14/17/19/22 và Autofill dòng 29/86 trong XML.
- Lỗi tương phản tin gửi phát hiện qua token. Pane portrait khởi tạo thừa là rủi ro từ source, chưa tái hiện trên máy. Xem [cách kiểm tra](REMAINING_TASKS.md).

Gradle 9.6.0 báo daemon IDLE khi chốt. Đã đóng AVD tạm chạy chỉ đọc. Không có yêu cầu chạy tiếp build cũ.
