# Messy · Xác minh bản sửa ngày 15/12/2026

Bản debug dùng cấu hình ứng dụng sẵn có. Đường dẫn build là `app/build/outputs/apk/debug/app-debug.apk`. Tệp bàn giao có tên **Messy-debug.apk**, dung lượng 71,044,664 byte. Đã dùng apksigner kiểm tra chữ ký APK v2 và so sánh bản sao với sản phẩm Gradle.

SHA-256 của APK là `ab53d03a286c030a9e5fb65a6ecde620c45ca68c0c8273f003e77dbb52395346`.

## Kiểm tra build ngày 15/12

- Đã mở thư mục chứa settings.gradle.kts và đồng bộ thành công Android Studio với JDK 25. Cấu hình chạy là app.
- Đã sửa cú pháp đường dẫn Windows trong local.properties để Lint không còn lỗi PropertyEscape. Tệp cấu hình này được tạo riêng trên mỗi máy.
- Đã thay Lombok bằng các phương thức Java trực tiếp, giữ đủ 66 phương thức và hàm khởi tạo công khai trên 7 lớp. Sáu tệp Java do Room tạo và cấu hình BuildConfig của Debug, Release giữ nguyên.
- Đã chạy lại Gradle build, testDebugUnitTest, lintDebug và đóng gói APK kiểm thử. Không chạy lại 41 ca trên máy ảo trong lần sửa build này. Ảnh giao diện và các kết quả máy ảo ở dưới ghi nhận ngày 14/12.

| Phạm vi | Kết quả |
|---|---|
| build --max-workers=2 | PASS · Tạo Debug và Release. Bản Release chưa ký. |
| assembleDebug và assembleDebugAndroidTest | PASS |
| testDebugUnitTest | PASS · 447 ca trong 47 bộ, không có lỗi hoặc ca bỏ qua |
| lintDebug | Không có lỗi. Có 51 cảnh báo trên 12 mô-đun. Còn cảnh báo phụ thuộc Gradle, tài nguyên cũ và màn hình debug. |
| Xác thực, cài đặt, chuyển phòng và ảnh giao diện | PASS · 14 ca |
| Menu, tải tệp, chọn tệp, vùng hiển thị, điều hướng | PASS · 20 ca |
| Hộp thư, chọn thành viên, tạo nhóm, bình chọn, cuộc gọi mô phỏng | PASS · 7 ca |
| Tổng số ca Android riêng biệt | **41/41 PASS**. Không cộng lại các lượt xoay máy, đổi cỡ chữ và kiểm tra hồi quy. |

## Cách đọc kết quả

- Dùng máy ảo Medium Phone API 37 chạy ngoại tuyến. Kích thước ghi nhận là 390 × 844 dp hoặc 844 × 390 dp, mật độ 320 dpi. Đã kiểm tra giao diện sáng và tối, chọn theo hệ thống, phím gửi, nhập tiếng Việt và phóng chữ lên 130% ở các luồng xác thực, chat và cài đặt. Kích thước từng ảnh được kiểm tra riêng khi lập ma trận.
- Kiểm thử chuyển A → B → A tại RESUMED giữ đúng bản nháp và không tạo phiên lại khi chọn cùng phòng. Bài kiểm thử dùng kho ngoại tuyến thật với callback trì hoãn kiểm tra nháp đã xóa, đã gửi và chưa sửa. Bộ chọn tệp chờ trả kết quả được hủy khi đóng phòng.
- Đã chạy lại sau khi hộp thoại System UI của máy ảo che màn hình. Ảnh của lượt bị che bị loại. Lượt 4 bao phủ 41 ca. Sau khi sửa phục hồi nháp và vùng soạn tin trên cửa sổ thấp, lượt 5 chạy lại các ca liên quan, gồm cả kiểm tra nút gửi nằm trọn trong vùng nhìn thấy.
- Có 58 biến thể hiển thị kèm ảnh trong [ma trận](QA_MATRIX.md). Còn 206 biến thể chưa có ảnh xác nhận riêng. Hai ảnh bổ sung là trang chính khi có phiên làm việc trên máy ảo. Xem [nhật ký từng lượt](ANDROID_TEST_LOG.md).
- Màn hình bình chọn dài đã được so trước và sau với cùng câu hỏi 200 ký tự ở chế độ tối và hướng ngang. Phần trả lời cuộn độc lập, các lựa chọn không bị nút đóng che.
- Không truy cập được canvas Figma để kiểm tra độ khớp từng điểm ảnh. Chưa thử TalkBack, điện thoại thật, máy chủ thật, truyền âm thanh hoặc video qua hai máy, gửi push thật và phiên đăng nhập thật. Dữ liệu giả lập không chứng minh các dịch vụ bên ngoài hoạt động.

## Chạy lại

Từ thư mục chứa settings.gradle.kts, dùng PowerShell với Android SDK đã cài. Bỏ tùy chọn --offline ở lần chạy đầu nếu máy chưa có cache.

~~~powershell
.\gradlew.bat :app:assembleDebug testDebugUnitTest lintDebug --offline --max-workers=2
.\gradlew.bat :app:assembleDebugAndroidTest "-PchatHostRunner=com.example.androidmessageapp.chat.ChatHostTestRunner" --offline
~~~

Chỉ cài APK test trên máy ảo riêng vì runner sử dụng dữ liệu và phiên giả lập. Thay mã máy ảo bằng mã do adb devices trả về. Ví dụ chạy nhóm kiểm thử chuyển phòng, menu, trạng thái và giao diện qua runner riêng như sau.

~~~powershell
$device = "emulator-5574"
$pkg = "com.example.androidmessageapp"
$runner = "$pkg.test/$pkg.chat.ChatHostTestRunner"
adb -s $device install -r -t app/build/outputs/apk/debug/app-debug.apk
adb -s $device install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
$hostCases = "DeviceChatHostAndroidTest","IdentityRouteAndroidTest","SettingsRouteAndroidTest","MessyScreenAndroidTest"
$controls = "ChatActionMenuAndroidTest","ChatActionPopupAndroidTest","ChatPickerControlsAndroidTest","ChatTransferControlsAndroidTest","ChatSurfaceAndroidTest","ChatWindowAndroidTest"
$hostClasses = ($hostCases | ForEach-Object { "$pkg.chat.$_" }) -join ","
$uiClasses = (($controls | ForEach-Object { "$pkg.chat.$_" }) + "$pkg.shell.ProductionNavigationAndroidTest") -join ","
adb -s $device shell am instrument -w -e class $hostClasses $runner
adb -s $device shell am instrument -w -e class $uiClasses $runner
adb -s $device shell am instrument -w -e class "$pkg.n4.N4UiJourneyInstrumentedTest" $runner
~~~

Ảnh gốc do bài kiểm thử ghi tại thư mục files/n4-device-qa trong vùng tệp ngoài của ứng dụng trên máy ảo. [Hướng dẫn build hiện có](BUILD_AND_TEST_GUIDE.md) ghi các yêu cầu SDK và các cách chạy riêng theo mô-đun.

---

## Hồ sơ trước khi cập nhật giao diện

> Nội dung bên dưới được giữ để tra cứu lịch sử. Kết quả và thứ tự ưu tiên mới nằm ở đầu tài liệu.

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
