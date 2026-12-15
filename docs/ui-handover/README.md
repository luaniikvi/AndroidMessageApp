# Messy · Giao diện Android

Mở thư mục có `settings.gradle.kts` trong Android Studio. Chọn cấu hình **app** và bản **debug**. Dùng JDK 25, Android SDK 37 và Build Tools 36.0.0. Thiết bị chạy Android 11 (API 30) trở lên. SDK của máy phát triển được Android Studio cấu hình riêng.

- [Kịch bản thiết kế](PROMPT_MESSY_UI.md) và [những phần đã triển khai](CURRENT_PROGRESS.md).
- [Kết quả kiểm thử](TEST_RESULTS.md) và [ma trận 66 mục × 4 cấu hình](QA_MATRIX.md).
- [Danh sách tệp thay đổi](ANDROID_CHANGES.md) và [phần cần xác minh tiếp](REMAINING_TASKS.md).

Ứng dụng khởi chạy qua ShellActivity, dùng cấu hình API sẵn có của dự án. Đăng nhập và nhắn tin với tài khoản thực cần kết nối tới máy chủ. Ảnh trong thư viện được tạo bằng bộ kiểm thử riêng, không cần tài khoản thật. Các kết quả này chưa xác nhận độ khớp từng điểm ảnh trên Figma.

---

## Hồ sơ trước khi cập nhật giao diện

> Nội dung bên dưới được giữ để tra cứu lịch sử. Kết quả và thứ tự ưu tiên mới nằm ở đầu tài liệu.

# Messy · bàn giao UI Android giữa kỳ

Mục tiêu là đưa [thiết kế Messy](https://www.figma.com/design/lCK3VvhpPF4igWqPKuAzQe/Messy?node-id=55-2) vào các luồng Java/XML đang chạy. Nhánh feat/ui-redesign, nền audit 92e2cabf97fb4ee26d9f1b28272f6a2513479759. Mốc 14–15/12/2026 tính cả thay đổi chưa commit. Máy khác chỉ nhận được thay đổi sau khi người phụ trách commit và push.

Bản debug dựng được, phù hợp để nhóm kiểm thử thăm dò. Đang dở 3D và còn phải xác minh 3C. Chưa đạt nghiệm thu UI hoặc sẵn sàng merge.

[Kịch bản hoàn thiện UI Messy](PROMPT_MESSY_UI.md) đi từ đăng nhập đến hộp thư, chat riêng và bình chọn nhóm. Bản cập nhật sau bàn giao đã thay logo và sửa màu chữ tin gửi. Các cảnh trong kịch bản là tiêu chí cho lần triển khai tiếp theo.

## Thứ tự đọc

1. [Tiến độ theo phase và 66 mục](CURRENT_PROGRESS.md) và [điểm tiếp tục](RESUME_CHECKPOINT.md).
2. [Nhiệm vụ cho người nhận hoặc AI](MASTER_TASK.md) và [việc ưu tiên](REMAINING_TASKS.md).
3. [264 frame và route Android](FIGMA_ANDROID_MAPPING.md), [Design System](DESIGN_SYSTEM.md) và [nhật ký source](SOURCE_CHANGE_LOG.md).
4. [Cấu hình và chạy test](BUILD_AND_TEST_GUIDE.md), sau đó so [kết quả audit](TEST_RESULTS.md).
5. [Giao nhận qua Git](GIT_HANDOVER.md) cùng [danh sách file](GIT_ADD.txt).

Người nhận cần quyền đọc file Figma để mở liên kết. Các kết luận triển khai trong bộ này có thể đọc độc lập. Kiểm tra Git trước khi sửa vì HEAD sẽ thay đổi sau commit bàn giao.
