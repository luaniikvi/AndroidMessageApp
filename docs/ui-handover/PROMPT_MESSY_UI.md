# Messy · Kịch bản hoàn thiện giao diện Android

## 01   Trải nghiệm cần đạt

Bạn là kỹ sư Android phụ trách UI/UX cho Messy, ứng dụng trò chuyện tiếng Việt. Hãy mở bản feat-ui-redesign tại thư mục chứa settings.gradle.kts. Đọc mã hiện tại rồi triển khai trực tiếp các thay đổi giao diện, chạy kiểm thử và báo cáo kết quả. Giữ những phần đã hoạt động tốt.

**Tình huống trình diễn**  
Minh chuẩn bị họp nhóm làm đồ án. Trong chưa đầy một phút, Minh cần tìm tin nhắn mới, trả lời một người bạn và xác nhận lịch với cả nhóm. Dùng tình huống này làm tiêu chí kiểm thử. Chỉ dùng tên và nội dung minh họa trong Preview, bản mẫu hoặc dữ liệu test.

**Cảnh 1 · Mở Messy và đăng nhập**  
Logo chữ M trong bong bóng xuất hiện nhẹ một lần. Mắt người dùng đi từ tên Messy đến ô email, mật khẩu và nút Đăng nhập. Cho phép hiện mật khẩu, dùng phím Xong, cuộn khi bàn phím mở. Khi gửi, khóa nút và thông báo tiến độ. Nếu sai, giữ email, đặt lỗi cạnh trường phù hợp, mở lại nút và tránh làm cả bố cục nhảy.

**Cảnh 2 · Tìm đúng người**  
Minh thấy “Lan Anh” có hai tin chưa đọc. Phân cấp rõ tên, thời gian, trích đoạn và huy hiệu. Chỉ dùng chữ đậm cho nội dung cần chú ý. Gõ “lan” để lọc. Xóa truy vấn phải trở về đúng danh sách và vị trí cuộn. Tách riêng hộp thư trống, không có kết quả và lỗi tải.

**Cảnh 3 · Trả lời rồi chuyển nhóm**  
Lan Anh hỏi “Chiều nay mình họp lúc mấy giờ?”. Minh nhấn giữ để trả lời “15 giờ ở thư viện nhé.” Hiển thị trích dẫn gọn, nút hủy rõ và một tin gửi duy nhất. Minh gõ dở “Mình mang laptop”, mở Nhóm đồ án, xem bình chọn giờ họp rồi quay lại. Bản nháp, vị trí đọc và hội thoại vẫn đúng. Không hiện thoáng qua tin của nhóm trong chat riêng.

**Cảnh 4 · Xoay ngang và đổi giao diện**  
Ở màn hình ngang, dùng danh sách bên trái và nội dung đang chọn bên phải khi đủ chỗ. Dọc chỉ tải khung cần hiển thị. Minh bật chế độ tối rồi mất mạng khi gửi. Giữ tin, báo trạng thái bằng chữ, cho thử lại khi phù hợp. Khi mạng trở lại, cùng một tin không được xuất hiện hai lần.

## 02   Ngôn ngữ hình ảnh và chuyển động

**Một màu nhấn, nhiều khoảng thở**  
Giữ Material 3 DayNight và Roboto hiện có. Dùng màu xanh cho hành động chính, tab đang chọn và dấu chưa đọc. Dùng màu ngữ nghĩa cho lỗi, thành công và trạng thái trực tuyến. Màn hình danh sách dùng nền liền, không bọc từng hàng trong thẻ đổ bóng. Tránh neon, hiệu ứng kính, gradient nhiều màu và họa tiết sau tin nhắn.

| Vai trò | Sáng | Tối |
|---|---|---|
| Nền trang · messy_background | #F8FAFC | #0B1220 |
| Bề mặt · messy_surface | #FFFFFF | #111B2E |
| Chữ chính · messy_text | #0F172A | #E6EDF7 |
| Điểm nhấn · messy_primary | #2563EB | #78A6FF |
| Nền tin gửi · messy_secondary | #EFF6FF | #152A4B |

**Bố cục và nhận diện**  
Ưu tiên kích thước sẵn có. Dùng lề 16–20 dp, khoảng cách 4/8/12/16/24 dp, tiêu đề 22–28 sp, nội dung 15–16 sp, nút chính cao 52 dp, vùng chạm tối thiểu 48 dp. Bo điều khiển 16 dp và khối lớn 24 dp. Giữ logo messy_logo_mark trắng trên xanh thương hiệu, kể cả nền tối. Phân biệt logo với icon điều hướng messy_ic_chat.

**Khung chat**  
Tin nhận căn đầu, tin gửi căn cuối. Bong bóng ôm nội dung, rộng tối đa khoảng 78% vùng chat trên điện thoại. Phân tách nội dung, tên người gửi trong nhóm, giờ và trạng thái. Giữ chữ messy_text trên nền tin gửi, kiểm tra tương phản chữ thường ít nhất 4,5∶1. Ô soạn tăng đến 4 dòng rồi cuộn. Khi đang xem tin cũ, hiện nút về tin mới, không kéo người đọc xuống cuối.

**Chuyển động có mục đích**  
Logo đăng nhập giữ hiệu ứng 180 ms từ 94% đến 100%. Khi có nội dung hợp lệ, đổi nút ghi âm sang gửi bằng mờ chéo 120 ms nếu luồng có ghi âm. Tin vừa gửi hiện dần và đi lên 6 dp trong 160 ms. Bảng thao tác mở từ dưới trong 200 ms. Dùng ripple Material cho chạm. Không chạy lại hiệu ứng khi cuộn, tái sử dụng hàng, xoay máy hoặc cập nhật trạng thái đã đọc. Khi hệ thống tắt chuyển động, hiển thị ngay trạng thái cuối.

## 03   Triển khai và nghiệm thu

**Đối chiếu trước khi sửa**  
Figma Messy · https://www.figma.com/design/lCK3VvhpPF4igWqPKuAzQe/Messy?node-id=55-2  
Đọc docs/ui-handover/ từ README.md, RESUME_CHECKPOINT.md, REMAINING_TASKS.md đến DESIGN_SYSTEM.md và FIGMA_ANDROID_MAPPING.md. Mở frame ở chế độ chỉ đọc nếu có quyền. Nếu chỉ có bảng ánh xạ, ghi rõ giới hạn khi báo cáo. Ưu tiên hành vi thật và khả năng đọc khi gặp mâu thuẫn.

**Bắt đầu bằng một luồng hoàn chỉnh**  
Ưu tiên 01 đăng nhập, 06 hộp thư, 17 chat cá nhân và 33 chat nhóm. Trước khi sửa vòng đời, thêm test A → B → A lúc RESUMED trong DeviceChatHostAndroidTest.java. Xác minh chọn lại cùng ID không tạo phiên mới. Kiểm tra ChatSurface, ChatSurfaceSession và ConversationPane khi xoay máy, mở thông báo, bubble và khi đang gọi. Không đăng ký lặp observer hay Socket.IO.

Dùng Java 11, XML Views và ViewBinding. Tận dụng app/foundation/ui, tài nguyên values và values-night. Theo đúng luồng IdentityFragment → id_login_brand, ConversationsScreen → ConversationAdapter → n4_conversation_row, DeviceChatActivity → ChatSurface → ChatMessageAdapter → chat_message_row. Xác minh view thực sự được hiển thị. Giữ ViewModel, Repository, xác thực, WebRTC, API, cơ sở dữ liệu và giao thức hiện có.

**Mở rộng sau khi luồng chính ổn định**  
Theo bảng 66 mục, hoàn thiện xác thực, danh bạ, menu tin nhắn và tệp, nhóm và bình chọn, cuộc gọi, hồ sơ và cài đặt. Rà từng trạng thái 62–66. Duy trì chức năng đang có, không thêm nút chưa hoạt động hoặc dữ liệu mẫu vào bản chạy thật. Không sửa canvas Figma, không tự commit, push hay merge.

**Điều kiện bàn giao**  
Kiểm tra dọc 390 × 844 và ngang 844 × 390 với sáng, tối và theo hệ thống. Thử font lớn, tên dài, dấu tiếng Việt, TalkBack, bàn phím, mất mạng và thao tác gửi liên tiếp. So ảnh trước và sau trên cùng cấu hình. Phân biệt rõ kết quả giả lập, thiết bị thật và phần chưa thử.

Chạy .\gradlew.bat :app:assembleDebug testDebugUnitTest lintDebug và kiểm thử thiết bị liên quan theo BUILD_AND_TEST_GUIDE.md. Ghi lại tệp đã sửa, đường dẫn APK, lỗi còn lại và cách tái hiện. Cập nhật tiến độ, checkpoint và ma trận 66 mục × 4 biến thể bằng PASS, FAIL, BLOCKED hoặc NOT TESTED theo bằng chứng. Không đánh dấu hoàn thành chỉ dựa vào Preview hoặc build.
