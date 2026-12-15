# Dựng bản debug trên máy mới

1. Mở đúng thư mục chứa cả `settings.gradle.kts`, `gradlew.bat` và `app` trong Android Studio hỗ trợ AGP 9.5.3. Dùng Gradle Wrapper 9.6.0 của repo.
2. Dùng JDK 25 theo `gradle/gradle-daemon-jvm.properties`. Có thể chọn JBR 25 đi kèm Android Studio. Nếu chạy ngoài IDE, đặt JAVA_HOME trỏ tới JDK 25. Mức source Java 11. Trong SDK Manager cài Android SDK Platform 37, Build Tools 36.0.0, Platform Tools và Emulator nếu cần. Compile và target 37, min 30. Để IDE tạo local.properties cho SDK máy mới. Thêm platform-tools vào PATH.
3. Sync Gradle với mạng để tải dependency. Giữ cấu hình appApiBaseUrl trong gradle.properties và kiểm tra môi trường do nhóm cấp trước E2E. Không bỏ kiểm tra cấu hình release. Không ghi thông tin đăng nhập vào repo.
4. Tại gốc repo dùng PowerShell. Trên Unix thay ./gradlew.bat bằng ./gradlew.

```powershell
java -version
./gradlew.bat --version
./gradlew.bat build testDebugUnitTest lintDebug assembleDebug :app:assembleDebugAndroidTest --continue
./gradlew.bat testDebugUnitTest --rerun-tasks
```

Kiểm tra mã thoát sau từng lệnh. Xem từng module tại build/test-results/testDebugUnitTest/TEST-*.xml và build/reports/lint-results-debug.xml. Cộng theo suite và severity, tránh cộng cả release hoặc HTML. APK debug nằm tại `app/build/outputs/apk/debug/app-debug.apk`.

## Khi không thấy nút Run hoặc tệp bị báo đỏ

- Nếu thanh công cụ không có cấu hình **app**, vào **File → Open** và kiểm tra thư mục gốc. Cây Android cần có các mục `app`, `app-shell`, `feature`, `foundation` và `Gradle Scripts`. Chọn **File → Sync Project with Gradle Files** khi cần đồng bộ lại.
- Khi Lint báo `PropertyEscape`, để Android Studio cấu hình SDK hoặc dùng cú pháp `sdk.dir=C\:/Users/<tên người dùng>/AppData/Local/Android/Sdk` trong `local.properties`. Tệp này phụ thuộc máy và không đi kèm ZIP.
- Các lớp thực thể Room và User đã khai báo phương thức bằng Java. Không cần cài plugin Lombok. Nếu chỉ tên tệp có màu đỏ, kiểm tra trạng thái Git bằng `git status --short`. Ký hiệu `??` biểu thị tệp chưa được Git theo dõi.

## Chạy lại đúng hai lớp instrumentation

Dùng AVD sạch API 37 hoặc máy test API 30+ đã bật USB debugging và cho phép ADB. Chọn serial trong danh sách. Dùng thiết bị dành cho test vì có thao tác logout. Nếu khác chữ ký, dùng AVD mới để bảo vệ dữ liệu cũ.

```powershell
adb devices -l
$serial = Read-Host "Serial thiết bị test"
./gradlew.bat :app:assembleDebugAndroidTest "-PchatHostRunner=com.example.androidmessageapp.chat.ChatHostTestRunner"
adb -s $serial install -r app/build/outputs/apk/debug/app-debug.apk
adb -s $serial install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb -s $serial shell am instrument -w -e class com.example.androidmessageapp.chat.DeviceChatHostAndroidTest,com.example.androidmessageapp.chat.IdentityRouteAndroidTest com.example.androidmessageapp.test/com.example.androidmessageapp.chat.ChatHostTestRunner
```

Chờ OK (10 tests). Giữ dấu nháy quanh thuộc tính Gradle trên PowerShell. Runner này cô lập host. Với kiểm thử production, mở ứng dụng debug bình thường trên hai thiết bị, dùng tài khoản thử riêng của nhóm. Gửi tin qua lại, xoay, đổi A → B → A, thử notification, offline rồi kết nối lại và gọi khi đổi màn hình. Ghi thiết bị, API, hướng, theme, bước tái hiện và kết quả theo từng ID trong [ma trận](FIGMA_ANDROID_MAPPING.md). Che thông tin cá nhân khi lưu ảnh.
