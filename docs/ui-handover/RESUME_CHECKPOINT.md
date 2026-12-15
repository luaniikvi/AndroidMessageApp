# Điểm tiếp tục · Messy Android

Dùng bản hiện tại trong thư mục chứa settings.gradle.kts. Đọc [kết quả mới nhất](TEST_RESULTS.md) và [ma trận Android](QA_MATRIX.md). Các nhận xét về thiếu tài nguyên và chưa chạy ca A → B → A trong hồ sơ cũ đã được xử lý.

Khi sửa chat, kiểm tra DeviceChatActivity, ChatSurface, ConversationPane, ProductionChatNavigation và ChatRepository.Conversation. Chạy lại DeviceChatHostAndroidTest, ProductionNavigationAndroidTest, ChatWindowAndroidTest và ChatOfflinePersistenceTest. Đặc biệt giữ điều kiện chỉ cập nhật tên khi instance của phòng và phiên đăng nhập vẫn còn hiệu lực.

Dùng ứng dụng kiểm thử ChatHostTestRunner cho các ca ngoại tuyến. Nếu cần xác nhận kết nối với máy chủ, dùng cấu hình chạy bình thường và tài khoản kiểm thử riêng.

---

## Hồ sơ trước khi cập nhật giao diện

> Nội dung bên dưới được giữ để tra cứu lịch sử. Kết quả và thứ tự ưu tiên mới nằm ở đầu tài liệu.

# Điểm tiếp tục · 14/12/2026

Nhánh feat/ui-redesign, nền 92e2cab. Dừng phát triển giữa 3D, còn nợ 3C. Trước audit, messy-final.log báo BOM ở ChatMessageAdapter.java. Khi kiểm kê, BOM Java đã hết, vẫn thiếu 4 symbol. Đã sửa riêng namespace R cho drawable và color. Bản hiện tại build được.

## Đi theo vòng đời

1. N4Activity chọn ConversationsScreen. Luồng thường gắn N4ListScreenBinding vào MessyInboxBinding.listHost, picker dùng danh sách trực tiếp. ConversationAdapter gắn n4_conversation_row. Chọn chat mở DeviceChatActivity. Kiểm tra riêng route PickConversation khi chuyển tiếp.
2. DeviceChatActivity kiểm tra ID và phiên, dùng device_chat, đọc ID đã lưu. Ngang có threads bên trái, chat_detail bên phải. MAIN dùng ConversationsRuntime.current() và ConversationPane nếu graph còn sống. Pane dùng ViewModelProvider, bỏ hội thoại ẩn, chuyển qua callback. BUBBLE tách riêng.
3. display bỏ qua ID hiện tại, đóng surface cũ trước khi tạo mới. ChatEntry lấy ChatViewModel theo ID và sessionGeneration, tạo ChatSurfaceSession cho view. ChatSurface đăng ký lifecycle, observer và launcher ghi âm. start chỉ mở lease nếu còn hoạt động và chưa có lease. stop nhả lease. close lưu stableKey và offset, bỏ observer, hủy launcher và đóng session. Draft đi qua model.draft và state.draft. Không suy ra giữ được cuộn khi tiến trình chết.
4. ConversationPane.close tháo adapter và listener cuộn. LiveData gắn Activity, cần kiểm tra đến DESTROYED. Kiểm tra cả N4Activity còn trong back stack. Không suy từ việc không tạo socket trực tiếp rằng số subscription luôn đúng.

## Bắt đầu phiên phát triển kế tiếp

Viết kiểm thử đổi A → B → A lúc RESUMED trước khi sửa. Kiểm tra portrait có threads GONE nhưng onCreate chỉ xét khác null, có thể tạo pane và tải danh sách thừa. Kiểm tra display thay action của Intent MAIN ngay lần mở đầu, Back, deep link, hoạt động song song với bubble và cuộc gọi. Đếm lease, observer và callback sau xoay, stop, logout. Sau đó xử lý độ tương phản tin gửi. Xem [ưu tiên](REMAINING_TASKS.md).


Audit · .gitignore mở riêng Markdown bàn giao. RESUME_CHECKPOINT.md ghi vòng đời. PASS 443 unit và 8 instrumentation trên giả lập, lint 60 cảnh báo. Đã xác thực ID và hướng của 264 frame bằng MCP. Tiếp theo ghi bảng và hướng dẫn.


Đã ghi CURRENT_PROGRESS.md và FIGMA_ANDROID_MAPPING.md đủ 66 mục. Build PASS, 443 + 8 PASS. Tiếp theo ghi hướng dẫn build, công việc còn lại và danh sách Git.


15/12 · Đã ghi BUILD_AND_TEST_GUIDE.md và TEST_RESULTS.md. Đếm lại XML xác nhận 60 warning, sửa số tạm 61. Build PASS, 443 unit và 8 AVD PASS. Tiếp theo hoàn tất tài liệu DS, phạm vi, Git.


15/12 · Đã ghi README.md, MASTER_TASK.md, DESIGN_SYSTEM.md và REMAINING_TASKS.md. Kết quả build không đổi. Tiếp theo kiểm tra danh sách theo Git và liên kết.


Chốt audit 15/12 · SOURCE_CHANGE_LOG.md, GIT_HANDOVER.md và GIT_ADD.txt đã hoàn thành. 88 file khớp Git ngoài 2 file IDE. 12 file bàn giao Git nhận đủ, 264 ID riêng biệt, liên kết nội bộ hợp lệ. Index trống. Build PASS, 443 unit, 8 AVD, lint 0 lỗi và 60 cảnh báo. Chờ chủ nhánh chuyển giao. Người nhận bắt đầu bằng test A → B → A của P0, chưa nghiệm thu A56.
