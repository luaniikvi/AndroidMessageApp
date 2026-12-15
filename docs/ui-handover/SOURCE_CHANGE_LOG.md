# Thay đổi trong bản Android hiện tại

Xem [danh sách so sánh tệp](ANDROID_CHANGES.md) với gói nguồn feat-ui-redesign được cung cấp. Mã nền tảng cùng các dịch vụ máy chủ được giữ nguyên. Các thay đổi tập trung vào giao diện, vòng đời, khôi phục nháp và kiểm thử Android. Không có thao tác commit, push hay merge.

---

## Hồ sơ trước khi cập nhật giao diện

> Nội dung bên dưới được giữ để tra cứu lịch sử. Kết quả và thứ tự ưu tiên mới nằm ở đầu tài liệu.

# Thay đổi so với 92e2cab

Git không lưu ranh giới giữa các phiên chưa commit. Phân loại dưới đây dựa trên working tree và log. Khi nhận lại có 25 file app sửa và 50 file app mới. Diff app bỏ CR cuối dòng có 654 dòng thêm và 146 dòng bỏ ở file đã theo dõi sau sửa. Hai file IDE ngoài phạm vi được giữ nguyên.

Phần code duy nhất sửa trong audit là hai dòng ChatMessageAdapter.java tham chiếu R của foundation.ui để khắc phục bốn lỗi compile. Phần khác của audit gồm ngoại lệ .gitignore và hồ sơ bên dưới. M là thay đổi đã theo dõi, mới là chưa được Git theo dõi tại thời điểm kiểm kê.

|Git|Đường dẫn|Mục đích|
|---|---|---|
|M|`.gitignore`|Cho Git nhận Markdown bàn giao dù có quy tắc *.md|
|M|`app/feature/chat/build.gradle.kts`|Khai báo trực tiếp foundation/ui để truy cập tài nguyên|
|M|`app/feature/chat/src/main/java/com/example/androidmessageapp/chat/view/ChatMessageAdapter.java`|Gắn màu và nền bubble, audit sửa namespace R|
|M|`app/feature/chat/src/main/java/com/example/androidmessageapp/chat/view/ChatSurface.java`|Giữ vị trí cuộn khi tháo và gắn surface|
|M|`app/feature/chat/src/main/java/com/example/androidmessageapp/chat/view/ChatViewModel.java`|Giữ anchor theo chat|
|M|`app/feature/chat/src/main/res/layout/chat_message_row.xml`|Định dạng hàng tin nhắn production|
|M|`app/feature/chat/src/main/res/layout/chat_surface.xml`|Bố trí nội dung chat và composer|
|M|`app/feature/conversations/src/main/java/com/example/androidmessageapp/feature/conversations/ui/ConversationAdapter.java`|Gắn hàng hội thoại production|
|mới|`app/feature/conversations/src/main/java/com/example/androidmessageapp/feature/conversations/ui/ConversationPane.java`|Hiển thị và chuyển hội thoại ở pane trái|
|M|`app/feature/conversations/src/main/java/com/example/androidmessageapp/feature/conversations/ui/ConversationsScreen.java`|Đưa danh sách vào host inbox, giữ picker|
|M|`app/feature/device/build.gradle.kts`|Cho device dùng pane conversations|
|M|`app/feature/device/src/main/java/com/example/member3/device/DeviceChatActivity.java`|Quản lý chuyển surface theo ID và vòng đời|
|mới|`app/feature/device/src/main/res/layout-land/device_chat.xml`|Bố cục host và vùng danh sách theo hướng|
|mới|`app/feature/device/src/main/res/layout/device_chat.xml`|Bố cục host và vùng danh sách theo hướng|
|M|`app/feature/identity/build.gradle.kts`|Khai báo trực tiếp foundation/ui để truy cập tài nguyên|
|M|`app/feature/identity/src/main/java/com/example/member3/identity/IdentityFragment.java`|Kết nối form auth và màn hình identity|
|M|`app/feature/identity/src/main/java/com/example/member3/identity/PeopleAdapter.java`|Hiển thị người trong danh sách|
|mới|`app/feature/identity/src/main/res/layout-land/id_login_screen.xml`|Bố trí id_login_screen cho màn hình ngang|
|mới|`app/feature/identity/src/main/res/layout-land/id_screen.xml`|Bố trí id_screen cho màn hình ngang|
|M|`app/feature/identity/src/main/res/layout/id_action.xml`|Bố trí id_action cho cấu hình mặc định|
|mới|`app/feature/identity/src/main/res/layout/id_login_brand.xml`|Bố trí id_login_brand cho cấu hình mặc định|
|mới|`app/feature/identity/src/main/res/layout/id_login_form.xml`|Bố trí id_login_form cho cấu hình mặc định|
|mới|`app/feature/identity/src/main/res/layout/id_login_screen.xml`|Bố trí id_login_screen cho cấu hình mặc định|
|M|`app/feature/identity/src/main/res/layout/id_person.xml`|Bố trí id_person cho cấu hình mặc định|
|M|`app/feature/identity/src/main/res/layout/id_screen.xml`|Bố trí id_screen cho cấu hình mặc định|
|mới|`app/feature/identity/src/main/res/values-land/id_login.xml`|Dùng chung tài nguyên id_login theo cấu hình Android|
|mới|`app/feature/identity/src/main/res/values/id_auth.xml`|Dùng chung tài nguyên id_auth theo cấu hình Android|
|mới|`app/feature/identity/src/main/res/values/id_login.xml`|Dùng chung tài nguyên id_login theo cấu hình Android|
|M|`app/foundation/ui/src/main/java/com/example/androidmessageapp/feature/n4/ui/Ui.java`|Áp dụng tài nguyên dùng chung|
|mới|`app/foundation/ui/src/main/res/color/messy_field_tint.xml`|Selector màu cho trạng thái điều khiển|
|mới|`app/foundation/ui/src/main/res/color/messy_navigation_tint.xml`|Selector màu cho trạng thái điều khiển|
|mới|`app/foundation/ui/src/main/res/color/messy_on_primary_tint.xml`|Selector màu cho trạng thái điều khiển|
|mới|`app/foundation/ui/src/main/res/color/messy_on_quiet_tint.xml`|Selector màu cho trạng thái điều khiển|
|mới|`app/foundation/ui/src/main/res/color/messy_on_reject_tint.xml`|Selector màu cho trạng thái điều khiển|
|mới|`app/foundation/ui/src/main/res/color/messy_primary_tint.xml`|Selector màu cho trạng thái điều khiển|
|mới|`app/foundation/ui/src/main/res/color/messy_quiet_tint.xml`|Selector màu cho trạng thái điều khiển|
|mới|`app/foundation/ui/src/main/res/color/messy_reject_tint.xml`|Selector màu cho trạng thái điều khiển|
|mới|`app/foundation/ui/src/main/res/drawable/messy_badge.xml`|Nền hoặc hình dạng thành phần dùng chung|
|mới|`app/foundation/ui/src/main/res/drawable/messy_bubble_received.xml`|Nền hoặc hình dạng thành phần dùng chung|
|mới|`app/foundation/ui/src/main/res/drawable/messy_bubble_sent.xml`|Nền hoặc hình dạng thành phần dùng chung|
|mới|`app/foundation/ui/src/main/res/drawable/messy_card.xml`|Nền hoặc hình dạng thành phần dùng chung|
|mới|`app/foundation/ui/src/main/res/drawable/messy_ic_attach.xml`|Vector thao tác|
|mới|`app/foundation/ui/src/main/res/drawable/messy_ic_chat.xml`|Vector thao tác|
|mới|`app/foundation/ui/src/main/res/drawable/messy_ic_eye.xml`|Vector thao tác|
|mới|`app/foundation/ui/src/main/res/drawable/messy_ic_plus.xml`|Vector thao tác|
|mới|`app/foundation/ui/src/main/res/drawable/messy_ic_search.xml`|Vector thao tác|
|mới|`app/foundation/ui/src/main/res/drawable/messy_ic_send.xml`|Vector thao tác|
|mới|`app/foundation/ui/src/main/res/drawable/messy_initial.xml`|Nền hoặc hình dạng thành phần dùng chung|
|mới|`app/foundation/ui/src/main/res/drawable/messy_input.xml`|Nền hoặc hình dạng thành phần dùng chung|
|mới|`app/foundation/ui/src/main/res/drawable/messy_logo_background.xml`|Nền hoặc hình dạng thành phần dùng chung|
|mới|`app/foundation/ui/src/main/res/drawable/messy_thread.xml`|Nền hoặc hình dạng thành phần dùng chung|
|mới|`app/foundation/ui/src/main/res/font/messy_roboto.ttf`|Font dùng chung|
|mới|`app/foundation/ui/src/main/res/layout-land/messy_inbox.xml`|Host chứa danh sách thật|
|mới|`app/foundation/ui/src/main/res/layout/messy_content_state.xml`|Bố trí messy_content_state cho cấu hình mặc định|
|mới|`app/foundation/ui/src/main/res/layout/messy_conversation_row.xml`|Mẫu hàng, adapter dùng hàng n4|
|mới|`app/foundation/ui/src/main/res/layout/messy_inbox.xml`|Host chứa danh sách thật|
|mới|`app/foundation/ui/src/main/res/layout/messy_message_bubble.xml`|Mẫu bubble, cần phân biệt hàng thật|
|mới|`app/foundation/ui/src/main/res/layout/messy_search.xml`|Bố trí messy_search cho cấu hình mặc định|
|M|`app/foundation/ui/src/main/res/layout/n4_conversation_row.xml`|Bố trí n4_conversation_row cho cấu hình mặc định|
|M|`app/foundation/ui/src/main/res/layout/n4_list_screen.xml`|Bố trí n4_list_screen cho cấu hình mặc định|
|M|`app/foundation/ui/src/main/res/layout/n4_person_row.xml`|Bố trí n4_person_row cho cấu hình mặc định|
|M|`app/foundation/ui/src/main/res/layout/n4_shell_screen.xml`|Bố trí n4_shell_screen cho cấu hình mặc định|
|mới|`app/foundation/ui/src/main/res/menu/messy_navigation.xml`|Dùng chung tài nguyên messy_navigation theo cấu hình Android|
|mới|`app/foundation/ui/src/main/res/raw/messy_roboto_license.txt`|Kèm giấy phép font|
|mới|`app/foundation/ui/src/main/res/values-night/messy_colors.xml`|Dùng chung tài nguyên messy_colors theo cấu hình Android|
|mới|`app/foundation/ui/src/main/res/values-w720dp/messy_navigation.xml`|Dùng chung tài nguyên messy_navigation theo cấu hình Android|
|mới|`app/foundation/ui/src/main/res/values/messy_colors.xml`|Dùng chung tài nguyên messy_colors theo cấu hình Android|
|mới|`app/foundation/ui/src/main/res/values/messy_dimens.xml`|Dùng chung tài nguyên messy_dimens theo cấu hình Android|
|mới|`app/foundation/ui/src/main/res/values/messy_navigation.xml`|Dùng chung tài nguyên messy_navigation theo cấu hình Android|
|mới|`app/foundation/ui/src/main/res/values/messy_strings.xml`|Dùng chung tài nguyên messy_strings theo cấu hình Android|
|mới|`app/foundation/ui/src/main/res/values/messy_styles.xml`|Dùng chung tài nguyên messy_styles theo cấu hình Android|
|mới|`app/foundation/ui/src/main/res/values/messy_theme.xml`|Kết nối giao diện DayNight với Messy|
|M|`app/foundation/ui/src/main/res/values/n4_theme.xml`|Kết nối giao diện DayNight với Messy|
|M|`app/src/chatHostTest/java/com/example/androidmessageapp/chat/IdentityRouteAndroidTest.java`|Đo login và kiểm tra route identity|
|M|`app/src/main/res/values-night/themes.xml`|Kết nối giao diện DayNight với Messy|
|M|`app/src/main/res/values/themes.xml`|Kết nối giao diện DayNight với Messy|
|mới|`docs/ui-handover/BUILD_AND_TEST_GUIDE.md`|Đóng gói BUILD_AND_TEST_GUIDE để người nhận dùng độc lập|
|mới|`docs/ui-handover/CURRENT_PROGRESS.md`|Đóng gói CURRENT_PROGRESS để người nhận dùng độc lập|
|mới|`docs/ui-handover/DESIGN_SYSTEM.md`|Đóng gói DESIGN_SYSTEM để người nhận dùng độc lập|
|mới|`docs/ui-handover/FIGMA_ANDROID_MAPPING.md`|Đóng gói FIGMA_ANDROID_MAPPING để người nhận dùng độc lập|
|mới|`docs/ui-handover/GIT_ADD.txt`|Đóng gói GIT_ADD để người nhận dùng độc lập|
|mới|`docs/ui-handover/GIT_HANDOVER.md`|Đóng gói GIT_HANDOVER để người nhận dùng độc lập|
|mới|`docs/ui-handover/MASTER_TASK.md`|Đóng gói MASTER_TASK để người nhận dùng độc lập|
|mới|`docs/ui-handover/README.md`|Đóng gói README để người nhận dùng độc lập|
|mới|`docs/ui-handover/REMAINING_TASKS.md`|Đóng gói REMAINING_TASKS để người nhận dùng độc lập|
|mới|`docs/ui-handover/RESUME_CHECKPOINT.md`|Đóng gói RESUME_CHECKPOINT để người nhận dùng độc lập|
|mới|`docs/ui-handover/SOURCE_CHANGE_LOG.md`|Đóng gói SOURCE_CHANGE_LOG để người nhận dùng độc lập|
|mới|`docs/ui-handover/TEST_RESULTS.md`|Đóng gói TEST_RESULTS để người nhận dùng độc lập|
