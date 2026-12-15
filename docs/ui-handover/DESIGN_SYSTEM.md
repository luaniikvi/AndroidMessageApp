# Sử dụng Design System 3A

Gốc tài nguyên là `app/foundation/ui/src/main/res`. Theme.Messy kế thừa Theme.Material3.DayNight.NoActionBar trong n4_theme.xml. Kiểm tra Theme.N4, Base.Theme.AndroidMessageApp ở app/src/main/res/values và values-night cùng các overlay trong messy_theme.xml khi thay theme. Để Android chọn màu đêm qua qualifier. Thử cả đổi System khi host đang mở.

|messy_colors.xml|Light|Dark|
|---|---|---|
|messy_primary|#2563EB|#78A6FF|
|messy_background|#F8FAFC|#0B1220|
|messy_surface|#FFFFFF|#111B2E|
|messy_text|#0F172A|#E6EDF7|
|messy_muted|#64748B|#94A3B8|
|messy_online|#22C55E|#4ADE80|
|messy_secondary|#EFF6FF|#152A4B|
|messy_outline|#E2E8F0|#263449|
|messy_ink|#2157CB|#94B9FF|
|messy_on_primary|#FFFFFF|#071933|
|messy_sub|#52647B|#AFBFD6|
|messy_danger|#BA243C|#FF9BA9|
|messy_accept|#08775F|#61DFBE|
|messy_mint|#D7F5EB|#103C38|
|messy_lilac|#EDE6FF|#302954|
|messy_plum|#6840B0|#CEB8FF|
|messy_red|#C62540|kế thừa|
|messy_green|#08775F|kế thừa|
|messy_white|#FFFFFF|kế thừa|
|messy_video|#162337|kế thừa|

## Thành phần

- Dùng @style/Messy.Text.Display (28sp), Heading (22sp), Title (18sp), Label, Body, Note, Small từ messy_styles.xml. Giữ font/messy_roboto.ttf cùng raw/messy_roboto_license.txt. Kiểm tra chữ lớn và dấu tiếng Việt.
- Chọn Messy.Button, Messy.Button.Quiet hoặc Messy.Button.Reject theo hành động. Dùng selector color/messy_*_tint cho trạng thái. Field, Input, Search, Avatar, AppBar, Navigation, Bubble, Bubble.Sent, Panel và Sheet cùng tiền tố Messy. Đặt chuỗi dùng chung trong messy_strings.xml.
- Tra messy_dimens.xml trước khi thêm kích thước. Field 60dp, nút 52dp, bo điều khiển 16dp, panel 24dp. messy_navigation.xml chọn chiều rộng 232dp hoặc 280dp từ w720dp. Giữ ID và kiểu view tương thích giữa layout và layout-land.
- Dùng drawable messy_ic_*, messy_input, messy_thread, messy_card, messy_initial, messy_badge và messy_bubble_received/sent. Trong chat_message_row, dùng messy_text cho chữ và messy_ink cho liên kết. Trên nền messy_secondary, tỷ lệ tương phản chữ thường đạt 16,40∶1 khi sáng và 12,17∶1 khi tối. Kiểm tra lại khi thêm trạng thái hoặc thay màu.
- Logo dùng chung drawable/messy_logo_mark.xml và nền messy_brand_blue cố định. Phần chữ M trong suốt để dùng với icon đơn sắc. Khung đăng nhập và hộp thư ngang dùng 72 dp, thanh tiêu đề dùng messy_toolbar_logo 32 dp. Launcher dùng inset đối xứng trên canvas 108 đơn vị. Nếu đổi đường nét, cập nhật cả các bản WebP. Biểu tượng tab Tin nhắn vẫn là messy_ic_chat.
- Module dùng tài nguyên trực tiếp cần dependency foundation/ui. Trong Java gọi com.example.androidmessageapp.foundation.ui.R cho tài nguyên thư viện. Ví dụ XML dùng android:textColor="@color/messy_text".
- Xem Preview với tools:text. Kiểm tra production tại chat_message_row và n4_conversation_row. Không lấy messy_message_bubble hoặc messy_conversation_row làm bằng chứng đã nối adapter. messy_inbox thật chứa listHost. Đối chiếu từng route trong [bảng](FIGMA_ANDROID_MAPPING.md).
