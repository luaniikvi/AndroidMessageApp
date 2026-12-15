# Phần chưa nghiệm thu

1. Mở [Figma Messy](https://www.figma.com/design/lCK3VvhpPF4igWqPKuAzQe/Messy?node-id=55-2) khi có quyền xem. Đối chiếu kiểu chữ, màu và khoảng cách của bốn cấu hình trong [ma trận](QA_MATRIX.md). Lần triển khai này sử dụng bảng ánh xạ và tài liệu thiết kế trong dự án.
2. Hoàn thành các biến thể còn NOT TESTED, đặc biệt danh bạ, quản trị nhóm, tệp, phát âm thanh, các trạng thái mạng và vòng đời cuộc gọi. Kiểm tra TalkBack và bàn phím trên thiết bị thật.
3. Xác minh bằng hai tài khoản thử nghiệm trên hai điện thoại. Thử xác thực, đồng bộ sau mất mạng, chuyển tiếp, upload, thông báo, bong bóng và cuộc gọi WebRTC có phương tiện thật.
4. Trước khi phát hành, kiểm tra lại cấu hình môi trường, khóa ký và các cảnh báo Lint. APK bàn giao được ký theo cấu hình debug.

Đã xử lý việc chuyển phòng khi đang hiển thị, thử lại đúng thao tác khi lỗi, và giới hạn vùng soạn tin. Kết quả được ghi trong [báo cáo kiểm thử](TEST_RESULTS.md).

---

## Hồ sơ trước khi cập nhật giao diện

> Nội dung bên dưới được giữ để tra cứu lịch sử. Kết quả và thứ tự ưu tiên mới nằm ở đầu tài liệu.

# Thứ tự xử lý sau bàn giao

Dùng ID để mở đúng [frame, class và XML](FIGMA_ANDROID_MAPPING.md). Các file dưới đây là điểm sửa hoặc bổ sung test. Giữ business logic trong repository, controller và model hiện có. Với mọi hàng, kiểm tra thêm việc cụ thể ở cột cuối ma trận, trên route thật ở cả bốn cấu hình.

|Ưu tiên và ID|File trọng tâm|Yêu cầu và điều kiện hoàn thành|
|---|---|---|
|P0 · 06, 17, 33|DeviceChatHostAndroidTest.java, DeviceChatActivity.java, ConversationPane.java, device_chat.xml cả hai hướng|Thêm test với graph có danh sách, chuyển A → B → A khi RESUMED. Dọc không tải pane ẩn, ngang MAIN có danh sách trái và chat phải. Chọn lại cùng ID không tạo session. Kiểm tra action lần mở đầu, Back, notification, deep link, bubble và picker đi đúng đích.|
|P0 · 17, 33|ChatSurface.java, ChatViewModel.java, DeviceChatActivity.java, DeviceChatHostAndroidTest.java|Đếm observer, callback và lease sau chuyển chat, xoay, stop/start, logout. Không nhân subscription Socket.IO, không còn callback host đóng. Giữ đúng draft, anchor, ID và phiên từng chat, không rò sang phiên khác. Thử khi đang gọi, âm thanh và video phải tiếp tục.|
|P0 · 17, 33|ChatMessageAdapter.java, chat_message_row.xml, messy_bubble_sent.xml|Đã bỏ gán màu chữ theo người gửi trong adapter và dùng messy_text trên nền messy_secondary. Tỷ lệ tương phản tính từ tài nguyên đạt 16,40∶1 khi sáng và 12,17∶1 khi tối. Còn kiểm tra trên màn hình thực với liên kết, các trạng thái gửi, căn cả hàng và nội dung dài.|
|P1 · 06–16|ConversationsScreen.java, ConversationAdapter.java, PeopleDialog.java, PeopleAdapter.java, IdentityFragment.java, messy_inbox.xml, n4_conversation_row.xml, id_person.xml|Rà phân trang, ẩn, tạo chat, tìm, quan hệ, chặn, điều hướng và phục hồi vị trí. Thử rỗng, lỗi và thử lại. Chọn người hoặc hàng phải mở đúng ID.|
|P1 · 17–30, 33|ChatSurface.java, ChatMessageAdapter.java, chat_surface.xml, chat_message_row.xml|Hoàn thiện toolbar, composer, menu, reply, forward, reaction, thu hồi, ghim, tìm, media, tải và thoại. IME không che ô nhập ngang. Gửi một lần, retry không trùng, cache và realtime khớp hai máy. Xử lý Overdraw dòng 7, so từng cảnh báo lint trước và sau.|
|P1 · 01–05|IdentityFragment.java, id_screen.xml, id_login_screen.xml, IdentityRouteAndroidTest.java|Giữ login đã đạt. Test đăng ký, yêu cầu mã, gửi lại, đặt lại và đổi mật khẩu với lỗi và thành công. Khóa nút khi gửi, xoay không giữ bí mật.|
|P2 · 31–41|CreateGroupActivity.java, GroupScreen.java, MemberAdapter.java, n4_list_screen.xml, n4_person_row.xml|Nối chọn nhiều, tạo, sửa, chuyển quyền và rời nhóm. Đúng quyền OWNER/ADMIN/MEMBER, phản ánh cập nhật trên máy thứ hai.|
|P2 · 42–46|CreatePollScreen.java, PollScreen.java, PollOptionAdapter.java, n4_form_screen.xml, n4_option_input.xml|Tạo, bỏ phiếu, đổi phiếu, đóng và xem kết quả. Kiểm tra quyền, lỗi, đồng bộ và khóa khi đã đóng.|
|P2 · 47–53|CallHistoryScreen.java, CallScreen.java, n4_call_screen.xml, n4_conversation_row.xml|Thử vào, đi, từ chối, mất mạng, quyền mic/camera, nối lại renderer sau xoay, kết thúc và lịch sử trên hai máy. Giữ WebRTC và signaling.|
|P2 · 54–61|IdentityFragment.java, DeviceSettingsFragment.java, id_screen.xml, device_settings.xml|Kiểm tra avatar, riêng tư, thông báo, bubble, logout và Light/Dark/System. Khởi động lại còn đúng tùy chọn, logout không còn dữ liệu phiên cũ.|
|P3 · 62–66|messy_content_state.xml, ConversationsScreen.java, IdentityFragment.java, ChatSurface.java|Gắn loading, empty, error, retry, offline, disabled theo dữ liệu thật. Mất mạng rồi kết nối lại không kẹt trạng thái hoặc mất draft.|
|P3 · QA và bàn giao cuối|DeviceChatHostAndroidTest.java, IdentityRouteAndroidTest.java, TEST_RESULTS.md, CURRENT_PROGRESS.md, GIT_HANDOVER.md|Chạy lại toàn bộ lệnh, so 264 ảnh, kiểm tra A56, hai máy, System, insets, font lớn, TalkBack và bàn phím. Ghi rõ kết quả, APK, phần bị chặn và cập nhật danh sách file trước khi đề xuất merge.|
