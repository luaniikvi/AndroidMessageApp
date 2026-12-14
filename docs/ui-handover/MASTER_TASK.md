# Nhiệm vụ cho phiên triển khai tiếp theo

Tiếp tục hoàn thiện UI Messy trên feat/ui-redesign đến Phase 5. Đây là yêu cầu thực thi cho người nhận sau bàn giao. Đọc [checkpoint](RESUME_CHECKPOINT.md), [tiến độ](CURRENT_PROGRESS.md), [thay đổi](SOURCE_CHANGE_LOG.md) và [việc còn lại](REMAINING_TASKS.md). Kiểm tra branch, HEAD mới sau bàn giao, diff, file mới, tiến trình và log nếu có. Xác minh lại production route trước khi sửa. Giữ phần 3A và 3B đã chạy đúng. Tiếp tục rủi ro 3C trước phần 3D dở dang, sau đó làm các bước còn lại liên tục.

## Phạm vi

|Đợt|Phạm vi và điểm tích hợp|Cổng kiểm tra|
|---|---|---|
| 3A | Token, style và thành phần dùng chung trong foundation/ui. XML login dọc, ngang trong feature/identity. Route.Auth → IdentityRouteActivity → IdentityFragment. | Build, test, lint và APK. |
| 3B | Hoàn thiện Auth, đăng ký, yêu cầu mã qua email, đặt lại và đổi mật khẩu trong IdentityFragment. | Sai thông tin, trường lỗi, khóa nút khi gửi, xoay không lưu bí mật. |
| 3C | ConversationsScreen, PeopleDialog, IdentityFragment và adapter cho hội thoại thường/ẩn, tạo chat, danh bạ, tìm, hồ sơ khác, lời mời và chặn. | Phân trang, quan hệ và quyền, các đích điều hướng thật. |
| 3D | DeviceChatActivity và ChatSurface, ChatMessageAdapter. Chat cá nhân/nhóm, composer, trả lời, chuyển tiếp, reaction, thu hồi, ghim, tìm, tệp, ghi và phát thoại. | Realtime, cache, IME, draft, không gửi lặp, tải lại, mở tệp hệ thống. |
| 3E | CreateGroupActivity, GroupScreen, CreatePollScreen và PollScreen. Dùng lại Roles hiện hành. | Ma trận OWNER, ADMIN, MEMBER, đổi phiếu, đóng, trạng thái lỗi. |
| 3F | CallScreen và CallHistoryScreen. Giữ WebRTC, CallController và signaling. | Gọi vào/đi, âm thanh, video, quyền, kết nối, kết thúc, gắn lại renderer sau xoay. |
| 3G | IdentityFragment và DeviceSettingsFragment. Hồ sơ, avatar, riêng tư, bảo mật, thông báo, bong bóng và theme. | Kiểm tra quyền Android, giao diện theo hệ thống và đăng xuất. |
| 3H | Rà loading, empty, offline, retry, disabled trên các host. | Hồi quy liên luồng, kiểm tra hai thiết bị, A56, so ảnh Figma và thống kê lint. |
|4|Final QA trên 66 mục, gồm menu và trạng thái|Đối chiếu 264 frame, kiểm tra hồi quy, build cuối, test, lint và APK|
|5|Bàn giao cuối|Cập nhật toàn bộ hồ sơ, bằng chứng, hạn chế, đường dẫn APK, danh sách Git và lệnh cho nhóm|

## Yêu cầu xuyên suốt

1. Dùng [Figma Messy](https://www.figma.com/design/lCK3VvhpPF4igWqPKuAzQe/Messy?node-id=55-2) qua MCP chỉ đọc. Theo [66 mục](FIGMA_ANDROID_MAPPING.md) và [Design System](DESIGN_SYSTEM.md). Giữ Java và XML xem được trong Preview. Không Kotlin, Compose, tài nguyên trùng hay dữ liệu giả trong production.
2. Chỉ điều chỉnh presentation, composition, navigation và lifecycle cần thiết. Giữ nguyên Backend, API, database, contracts và nghiệp vụ. Kiểm tra từ entry point tới binding, adapter, dữ liệu và hành động thật. XML riêng chưa đủ.
3. N4Activity giữ danh sách, DeviceChatActivity giữ chat. Ngang chọn hội thoại trái và đọc chat phải. Giữ ID, draft, vị trí cuộn, phiên, Back, deep link, notification, bubble và cuộc gọi. Không đăng ký Socket.IO trùng, tránh tạo ChatSurfaceSession thừa. Nếu vướng kiến trúc, ghi bằng chứng, phạm vi chặn rồi làm phần độc lập.
4. Từng mục cần Portrait Light, Portrait Dark, Landscape Light, Landscape Dark và đổi System. Kiểm tra loading, empty, error, offline, retry, disabled, WindowInsets, bàn phím, vùng chạm, độ tương phản, TalkBack, cỡ chữ lớn, quyền, xoay, nền và khôi phục. Lưu bằng chứng so ảnh từng frame và regression luồng thật.
5. Sau mỗi nhóm nhỏ cập nhật RESUME_CHECKPOINT.md, CURRENT_PROGRESS.md, SOURCE_CHANGE_LOG.md và TEST_RESULTS.md tại đây. Ghi file mới/sửa, việc xong, build gần nhất, phần dở và bước kế tiếp. Nếu máy có nhật ký implementation riêng thì đồng bộ IMPLEMENTATION_PROGRESS.md. Lưu trước khi hết context. Không dừng xin duyệt từng phase.
6. Sau mỗi phase chạy kiểm thử phù hợp và sửa hồi quy. Giữ ít nhất 443 unit test hiện có, 0 lint error, so từng cảnh báo với baseline 60. Không tắt test hoặc che lint. Theo [hướng dẫn](BUILD_AND_TEST_GUIDE.md) chạy build, unit, lint, assembleDebug, biên dịch instrumentation và xuất APK cuối. A56 chưa có thì làm tiếp phần không cần máy. Phân biệt PASS, FAIL, BLOCKED, NOT TESTED. Đánh giá triển khai COMPLETE, PARTIAL, NOT STARTED riêng.
7. Không sửa main, reset, checkout, xóa hoặc ghi đè thay đổi local. Không tự stage, commit, push, merge. Bảo vệ bí mật và dữ liệu cá nhân. Chốt tài liệu độc lập, nêu lỗi, việc còn lại, file cần add, commit message, push và cách pull. Không đưa APK, output, cấu hình IDE hoặc môi trường vào Git.
