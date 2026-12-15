# Tiến độ giao diện Messy · 14/12/2026

| Khu vực | Đã triển khai |
|---|---|
| Nhận diện và tài khoản | Logo chữ M trong bong bóng, biểu tượng ứng dụng thường và tròn, trang chào, đăng nhập, tạo tài khoản, quên và đặt lại mật khẩu. Lỗi nằm gần trường liên quan. |
| Hộp thư và danh bạ | Lọc tất cả, chưa đọc hoặc nhóm, tìm kiếm và khôi phục vị trí. Hàng có tên, thời gian, trích đoạn, trạng thái, huy hiệu và ảnh đại diện dự phòng. Tách trạng thái rỗng, lỗi và thử lại. |
| Chat riêng và nhóm | Bong bóng giới hạn chiều rộng, phân biệt người gửi, thời gian, trích dẫn và trạng thái. Nhấn giữ để mở bảng thao tác. Có tìm kiếm, ghim và đi đến tin mới. Hành động hiển thị theo quyền và loại cuộc trò chuyện. |
| Đổi hội thoại | Tách bản nháp, bỏ đăng ký cũ, bỏ qua kết quả chọn tệp và tên đến trễ, không tạo lại phiên nếu chọn cùng phòng. Không để bản lưu trễ khôi phục lại nháp đã xóa hoặc gửi. |
| Nhóm và bình chọn | Chọn thành viên, kiểm tra biểu mẫu, xác nhận thao tác quản trị, tạo và đóng bình chọn. Màn hình ngang cuộn riêng câu hỏi và danh sách lựa chọn. |
| Cuộc gọi và thiết bị | Lịch sử, cuộc gọi đến, gọi thoại và video, quyền truy cập, tùy chọn giao diện, thông báo và bong bóng. |
| Trình bày | Material DayNight dùng xanh làm màu nhấn. Hiệu ứng ở logo, nút gửi, tin mới và bảng thao tác. Giữ chỗ cho bộ soạn tin khi cửa sổ thấp. |

Các hạng mục trên mô tả mã đã triển khai. Mức kiểm chứng từng biến thể được ghi trong [ma trận Android](QA_MATRIX.md). Xem [nhật ký build và kiểm thử](TEST_RESULTS.md).

---

## Hồ sơ trước khi cập nhật giao diện

> Nội dung bên dưới được giữ để tra cứu lịch sử. Kết quả và thứ tự ưu tiên mới nằm ở đầu tài liệu.

# Tiến độ 14/12/2026

COMPLETE đánh giá phần triển khai đã có kiểm tra phù hợp trong phạm vi ghi rõ. Duyệt ảnh và nghiệm thu thiết bị là cổng riêng. NOT STARTED chỉ phần redesign chuyên biệt. Nhiều chức năng đã tồn tại trước nhánh.

|Giai đoạn|Trạng thái|Bằng chứng và giới hạn|
|---|---|---|
|3A|COMPLETE|Theme, token, login được gắn thật. Build và đo layout 4 cấu hình đạt.|
|3B|PARTIAL|Form auth, validation và phục hồi đã tích hợp. Có test mở đăng ký, quên mật khẩu. Thiếu xác nhận trọn luồng 02–05.|
|3C|PARTIAL|Danh sách, điều hướng, danh bạ và pane đã nối một phần. Chưa xác minh đổi chat, deep link và số lease.|
|3D|PARTIAL|Đã gắn nền, input, gửi, bubble và anchor. Đã sửa màu chữ tin gửi sau bàn giao. Còn kiểm tra trạng thái, liên kết, toolbar và IME.|
|3E|NOT STARTED|Chưa có thay đổi riêng nhóm và poll. Chat nhóm dùng chung 3D.|
|3F|NOT STARTED|Lịch sử hưởng hàng dùng chung. Chưa thiết kế riêng cuộc gọi.|
|3G|NOT STARTED|Có thay đổi gián tiếp qua IdentityFragment và theme.|
|3H|PARTIAL|Có xử lý một số trạng thái riêng lẻ. Chưa tích hợp xuyên luồng.|
|4|PARTIAL|Build, unit, lint và 8 test giả lập. A56 BLOCKED. So ảnh và hai máy NOT TESTED.|
|5|PARTIAL|Bộ bàn giao giữa kỳ COMPLETE. Bàn giao bản cuối chờ QA và các phase trên.|

## Theo mục

Đọc cùng [bảng route và 264 frame](FIGMA_ANDROID_MAPPING.md). Mục 01 hoàn thành ở phạm vi triển khai và test layout. Chưa có mục nào được nghiệm thu hình ảnh trên thiết bị thật.

|ID|Mục|Triển khai|Test|Tiếp theo|
|---|---|---|---|---|
|01|Chào mừng trở lại `login`|COMPLETE|PASS đo + route|Duyệt ảnh và IME trên A56|
|02|Tạo tài khoản `register`|PARTIAL|PASS mở|Xác nhận đăng ký, lỗi trùng email|
|03|Quên mật khẩu `forgot`|PARTIAL|PASS mở reset|Kiểm tra yêu cầu mã và gửi lại|
|04|Đặt lại mật khẩu `reset`|PARTIAL|NOT TESTED|Kiểm tra mã hết hạn và mật khẩu mới|
|05|Đổi mật khẩu `password`|PARTIAL|NOT TESTED|Thử đổi mật khẩu từ self|
|06|Messy `inbox`|PARTIAL|NOT TESTED|Phân trang và chọn lại sau xoay|
|07|Cuộc trò chuyện mới `new`|PARTIAL|NOT TESTED|Chọn người và mở đúng chat|
|08|Hội thoại đã ẩn `hidden`|PARTIAL|NOT TESTED|Ẩn, hiện và loại khỏi pane|
|09|Danh bạ `friends`|PARTIAL|NOT TESTED|Điều hướng danh bạ và xóa bạn|
|10|Tìm người dùng `people`|PARTIAL|PASS route lỗi|Tìm rỗng, tìm tiếp, hủy tìm|
|11|Hồ sơ `other`|PARTIAL|PASS route lỗi|Kiểm tra quyền xem hồ sơ|
|12|Lời mời đã gửi `sent`|PARTIAL|NOT TESTED|Thu hồi lời mời|
|13|Lời mời kết bạn `requests`|PARTIAL|NOT TESTED|Nhận và từ chối lời mời|
|14|Danh sách chặn `blocked`|PARTIAL|NOT TESTED|Làm mới danh sách chặn|
|15|Chặn người dùng `block`|PARTIAL|NOT TESTED|Xác nhận chặn và lỗi|
|16|Bỏ chặn `unblock`|PARTIAL|NOT TESTED|Xác nhận bỏ chặn và cập nhật|
|17|Chat cá nhân `chat`|PARTIAL|PASS host|Sửa tương phản và kiểm tra nháp A/B|
|18|Thông tin hội thoại `info`|PARTIAL|NOT TESTED|Đối chiếu menu DIRECT, thiếu trang riêng|
|19|Thao tác tin nhắn `actions`|PARTIAL|NOT TESTED|Menu dài, quyền và vị trí neo|
|20|Trả lời `reply`|PARTIAL|NOT TESTED|Hủy trả lời, xoay khi nhập|
|21|Chuyển tiếp `forward`|PARTIAL|NOT TESTED|Hủy picker và gửi đúng một lần|
|22|Bày tỏ cảm xúc `reaction`|PARTIAL|NOT TESTED|Đồng bộ reaction hai máy|
|23|Thu hồi tin nhắn `recall`|PARTIAL|NOT TESTED|Tin đã thu hồi và quyền thao tác|
|24|Tin nhắn đã ghim `pinned`|PARTIAL|NOT TESTED|Ghim, bỏ ghim, nhảy tới tin|
|25|Tìm tin nhắn `find`|PARTIAL|NOT TESTED|Tìm kiếm, rỗng và chuyển kết quả|
|26|Gửi ảnh và tệp `media`|PARTIAL|NOT TESTED|Chọn tệp, hủy và thử lại|
|27|Ảnh đính kèm `photo`|PARTIAL|NOT TESTED|Kiểm tra ảnh và mở ngoài ứng dụng|
|28|Thông tin tệp `file`|PARTIAL|NOT TESTED|Tên dài, kích thước và tiến độ|
|29|Đã tải xuống `download`|PARTIAL|NOT TESTED|Kiểm tra URI và ứng dụng nhận|
|30|Tin nhắn thoại `voice`|PARTIAL|NOT TESTED|Quyền mic, phát và gián đoạn|
|31|Tạo nhóm `create`|NOT STARTED|NOT TESTED|Thiết kế form và lỗi tạo nhóm|
|32|Chọn thành viên `pick`|NOT STARTED|NOT TESTED|Chip chọn nhiều và hủy|
|33|Nhóm dự án `group`|PARTIAL|NOT TESTED|Tin nhóm và chuyển sang chi tiết|
|34|Thông tin nhóm `details`|NOT STARTED|NOT TESTED|Trạng thái theo vai trò|
|35|Thành viên `members`|NOT STARTED|NOT TESTED|Phân trang thành viên|
|36|Thêm thành viên `add`|NOT STARTED|NOT TESTED|Chọn người và cập nhật sau thêm|
|37|Chỉnh sửa nhóm `rename`|NOT STARTED|NOT TESTED|Kiểm tra đổi tên và lỗi|
|38|Quyền thành viên `roles`|NOT STARTED|NOT TESTED|Ràng buộc OWNER ADMIN MEMBER|
|39|Chuyển quyền `transfer`|NOT STARTED|NOT TESTED|Xác nhận chuyển chủ|
|40|Xóa thành viên `remove`|NOT STARTED|NOT TESTED|Xác nhận xóa và quyền|
|41|Rời nhóm `leave`|NOT STARTED|NOT TESTED|Rời nhóm, xử lý back stack|
|42|Tạo bình chọn `makepoll`|NOT STARTED|NOT TESTED|Thêm bớt lựa chọn và validation|
|43|Bình chọn `poll`|NOT STARTED|NOT TESTED|Chọn và gửi phiếu|
|44|Kết quả bình chọn `voted`|NOT STARTED|NOT TESTED|Đổi phiếu, đồng bộ kết quả|
|45|Đóng bình chọn `closepoll`|NOT STARTED|NOT TESTED|Kiểm tra quyền đóng|
|46|Kết quả cuối cùng `results`|NOT STARTED|NOT TESTED|Khóa thao tác khi đã đóng|
|47|Cuộc gọi `history`|NOT STARTED|NOT TESTED|Lịch sử và gọi lại|
|48|Gọi thoại `audio`|NOT STARTED|NOT TESTED|Đổi thiết bị âm thanh, mic|
|49|Gọi video `video`|NOT STARTED|NOT TESTED|Xoay, camera và khung hình|
|50|Cuộc gọi đến `incoming`|NOT STARTED|NOT TESTED|Nhận hoặc từ chối khi khóa màn hình|
|51|Cuộc gọi đi `outgoing`|NOT STARTED|NOT TESTED|Hủy cuộc gọi đi|
|52|Kết nối `connecting`|NOT STARTED|NOT TESTED|Kết nối lại và timeout|
|53|Kết thúc `ended`|NOT STARTED|NOT TESTED|Lý do kết thúc và Back|
|54|Cá nhân `profile`|NOT STARTED|PASS một phần host|Thông tin và ảnh đại diện|
|55|Chỉnh sửa hồ sơ `edit`|NOT STARTED|NOT TESTED|Lưu, hủy, lỗi tải ảnh|
|56|Quyền riêng tư `privacy`|NOT STARTED|NOT TESTED|Phạm vi xem và hiển thị hoạt động|
|57|Cài đặt thiết bị `device`|NOT STARTED|NOT TESTED|Quyền và trạng thái hệ thống|
|58|Thông báo `notify`|NOT STARTED|NOT TESTED|Kênh thông báo và bong bóng|
|59|Giao diện `theme`|NOT STARTED|NOT TESTED|Đổi sáng tối giữ trang|
|60|Đăng xuất `logout`|NOT STARTED|NOT TESTED|Xác nhận và dọn phiên|
|61|Theo hệ thống `system`|NOT STARTED|NOT TESTED|Theo thay đổi giao diện hệ thống|
|62|Đang tải `loading`|PARTIAL|NOT TESTED|Ẩn tải khi có dữ liệu|
|63|Chưa có hội thoại `empty`|PARTIAL|NOT TESTED|Tách rỗng và không có kết quả|
|64|Không thể tải `error`|PARTIAL|NOT TESTED|Phân loại lỗi và retry|
|65|Mất kết nối `offline`|PARTIAL|NOT TESTED|Đồng bộ lại không gửi trùng|
|66|Đang gửi `disabled`|PARTIAL|NOT TESTED|Khóa nút, mở lại khi lỗi|
