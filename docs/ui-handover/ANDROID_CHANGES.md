# Các tệp Android đã thay đổi

Bản so sánh với AndroidMessageApp-feat-ui-redesign.zip người dùng cung cấp. Không tính thay đổi xuống dòng CRLF, tệp biên dịch, cấu hình IDE riêng và tài liệu bàn giao.

Có 119 tệp Android được cập nhật, gồm 34 tệp mới và 85 tệp thay đổi.

| Mô-đun | Tệp mới | Tệp sửa |
|---|---:|---:|
| app/build.gradle.kts | 0 | 1 |
| app/feature/calls | 0 | 3 |
| app/feature/chat | 9 | 11 |
| app/feature/conversations | 1 | 13 |
| app/feature/device | 0 | 4 |
| app/feature/identity | 1 | 5 |
| app/foundation/ui | 22 | 17 |
| app/shell/src | 0 | 1 |
| app/src/androidTest | 0 | 4 |
| app/src/chatHostTest | 1 | 4 |
| app/src/main | 0 | 22 |

Ngoài thư mục app, danh mục gradle/libs.versions.toml đã bỏ các khai báo Lombok. Xem README.md ở thư mục gốc để mở dự án đúng cách.

## Đường dẫn từ thư mục gốc

| Thao tác | Tệp |
|---|---|
| Sửa | `app/build.gradle.kts` |
| Sửa | `app/feature/calls/src/main/java/com/example/androidmessageapp/feature/calls/ui/CallHistoryAdapter.java` |
| Sửa | `app/feature/calls/src/main/java/com/example/androidmessageapp/feature/calls/ui/CallHistoryScreen.java` |
| Sửa | `app/feature/calls/src/main/java/com/example/androidmessageapp/feature/calls/ui/CallScreen.java` |
| Sửa | `app/feature/chat/src/main/java/com/example/androidmessageapp/chat/data/ChatRepository.java` |
| Thêm | `app/feature/chat/src/main/java/com/example/androidmessageapp/chat/view/ChatActionSheet.java` |
| Thêm | `app/feature/chat/src/main/java/com/example/androidmessageapp/chat/view/ChatBubbleLayout.java` |
| Sửa | `app/feature/chat/src/main/java/com/example/androidmessageapp/chat/view/ChatMessageAdapter.java` |
| Sửa | `app/feature/chat/src/main/java/com/example/androidmessageapp/chat/view/ChatMessageFormat.java` |
| Sửa | `app/feature/chat/src/main/java/com/example/androidmessageapp/chat/view/ChatNavigation.java` |
| Sửa | `app/feature/chat/src/main/java/com/example/androidmessageapp/chat/view/ChatSurface.java` |
| Sửa | `app/feature/chat/src/main/java/com/example/androidmessageapp/chat/view/ChatViewModel.java` |
| Thêm | `app/feature/chat/src/main/res/drawable/chat_action_circle.xml` |
| Thêm | `app/feature/chat/src/main/res/drawable/chat_field.xml` |
| Thêm | `app/feature/chat/src/main/res/drawable/chat_quote.xml` |
| Thêm | `app/feature/chat/src/main/res/layout/chat_action_sheet.xml` |
| Sửa | `app/feature/chat/src/main/res/layout/chat_message_row.xml` |
| Thêm | `app/feature/chat/src/main/res/layout/chat_sheet_action.xml` |
| Sửa | `app/feature/chat/src/main/res/layout/chat_surface.xml` |
| Thêm | `app/feature/chat/src/main/res/values-land/chat_lines.xml` |
| Thêm | `app/feature/chat/src/main/res/values/chat_styles.xml` |
| Sửa | `app/feature/chat/src/main/res/values/strings.xml` |
| Sửa | `app/feature/chat/src/test/java/com/example/androidmessageapp/chat/ChatOfflinePersistenceTest.java` |
| Sửa | `app/feature/chat/src/test/java/com/example/androidmessageapp/chat/view/ChatMessageFormatTest.java` |
| Sửa | `app/feature/conversations/src/main/java/com/example/androidmessageapp/feature/conversations/ui/ConversationAdapter.java` |
| Sửa | `app/feature/conversations/src/main/java/com/example/androidmessageapp/feature/conversations/ui/ConversationPane.java` |
| Sửa | `app/feature/conversations/src/main/java/com/example/androidmessageapp/feature/conversations/ui/ConversationsScreen.java` |
| Sửa | `app/feature/conversations/src/main/java/com/example/androidmessageapp/feature/conversations/ui/ConversationsViewModel.java` |
| Thêm | `app/feature/conversations/src/main/java/com/example/androidmessageapp/feature/conversations/ui/InboxList.java` |
| Sửa | `app/feature/conversations/src/main/java/com/example/androidmessageapp/feature/groups/ui/CreateGroupActivity.java` |
| Sửa | `app/feature/conversations/src/main/java/com/example/androidmessageapp/feature/groups/ui/GroupScreen.java` |
| Sửa | `app/feature/conversations/src/main/java/com/example/androidmessageapp/feature/groups/ui/GroupViewModel.java` |
| Sửa | `app/feature/conversations/src/main/java/com/example/androidmessageapp/feature/groups/ui/MemberAdapter.java` |
| Sửa | `app/feature/conversations/src/main/java/com/example/androidmessageapp/feature/groups/ui/PeopleDialog.java` |
| Sửa | `app/feature/conversations/src/main/java/com/example/androidmessageapp/feature/groups/ui/PeopleViewModel.java` |
| Sửa | `app/feature/conversations/src/main/java/com/example/androidmessageapp/feature/polls/ui/CreatePollScreen.java` |
| Sửa | `app/feature/conversations/src/main/java/com/example/androidmessageapp/feature/polls/ui/PollOptionAdapter.java` |
| Sửa | `app/feature/conversations/src/main/java/com/example/androidmessageapp/feature/polls/ui/PollScreen.java` |
| Sửa | `app/feature/device/src/main/java/com/example/member3/device/DeviceChatActivity.java` |
| Sửa | `app/feature/device/src/main/java/com/example/member3/device/DeviceSettingsFragment.java` |
| Sửa | `app/feature/device/src/main/res/layout/device_chat.xml` |
| Sửa | `app/feature/device/src/main/res/layout/device_settings.xml` |
| Sửa | `app/feature/identity/src/main/java/com/example/member3/identity/IdentityFragment.java` |
| Sửa | `app/feature/identity/src/main/res/layout/id_login_brand.xml` |
| Sửa | `app/feature/identity/src/main/res/layout/id_login_form.xml` |
| Sửa | `app/feature/identity/src/main/res/layout/id_login_screen.xml` |
| Thêm | `app/feature/identity/src/main/res/layout/id_profile_action.xml` |
| Sửa | `app/feature/identity/src/main/res/values/values.xml` |
| Thêm | `app/foundation/ui/src/main/res/color/call_control_icon.xml` |
| Thêm | `app/foundation/ui/src/main/res/color/call_control_surface.xml` |
| Thêm | `app/foundation/ui/src/main/res/color/inbox_filter_surface.xml` |
| Thêm | `app/foundation/ui/src/main/res/color/inbox_filter_text.xml` |
| Thêm | `app/foundation/ui/src/main/res/drawable/call_ic_end.xml` |
| Thêm | `app/foundation/ui/src/main/res/drawable/inbox_presence.xml` |
| Sửa | `app/foundation/ui/src/main/res/drawable/messy_logo_background.xml` |
| Thêm | `app/foundation/ui/src/main/res/drawable/messy_logo_mark.xml` |
| Thêm | `app/foundation/ui/src/main/res/drawable/messy_nav_arrow.xml` |
| Thêm | `app/foundation/ui/src/main/res/drawable/messy_nav_lock.xml` |
| Thêm | `app/foundation/ui/src/main/res/drawable/messy_nav_logout.xml` |
| Thêm | `app/foundation/ui/src/main/res/drawable/messy_nav_photo.xml` |
| Thêm | `app/foundation/ui/src/main/res/drawable/messy_nav_settings.xml` |
| Thêm | `app/foundation/ui/src/main/res/drawable/messy_toolbar_logo.xml` |
| Thêm | `app/foundation/ui/src/main/res/drawable/messy_welcome.xml` |
| Thêm | `app/foundation/ui/src/main/res/drawable/poll_choice_background.xml` |
| Sửa | `app/foundation/ui/src/main/res/layout-land/messy_inbox.xml` |
| Thêm | `app/foundation/ui/src/main/res/layout-land/n4_poll_option_row.xml` |
| Thêm | `app/foundation/ui/src/main/res/layout-land/n4_poll_screen.xml` |
| Sửa | `app/foundation/ui/src/main/res/layout/messy_inbox.xml` |
| Sửa | `app/foundation/ui/src/main/res/layout/n4_call_screen.xml` |
| Sửa | `app/foundation/ui/src/main/res/layout/n4_conversation_row.xml` |
| Sửa | `app/foundation/ui/src/main/res/layout/n4_form_screen.xml` |
| Sửa | `app/foundation/ui/src/main/res/layout/n4_list_screen.xml` |
| Sửa | `app/foundation/ui/src/main/res/layout/n4_option_input.xml` |
| Sửa | `app/foundation/ui/src/main/res/layout/n4_person_row.xml` |
| Sửa | `app/foundation/ui/src/main/res/layout/n4_poll_option_row.xml` |
| Sửa | `app/foundation/ui/src/main/res/layout/n4_poll_screen.xml` |
| Sửa | `app/foundation/ui/src/main/res/layout/n4_shell_screen.xml` |
| Thêm | `app/foundation/ui/src/main/res/values-land/call_appearance.xml` |
| Thêm | `app/foundation/ui/src/main/res/values/call_appearance.xml` |
| Thêm | `app/foundation/ui/src/main/res/values/group_poll_labels.xml` |
| Thêm | `app/foundation/ui/src/main/res/values/inbox_resources.xml` |
| Thêm | `app/foundation/ui/src/main/res/values/messy_actions.xml` |
| Sửa | `app/foundation/ui/src/main/res/values/messy_colors.xml` |
| Sửa | `app/foundation/ui/src/main/res/values/n4_colors.xml` |
| Sửa | `app/foundation/ui/src/main/res/values/n4_plurals.xml` |
| Sửa | `app/foundation/ui/src/main/res/values/n4_shell_strings.xml` |
| Sửa | `app/foundation/ui/src/main/res/values/n4_strings.xml` |
| Sửa | `app/shell/src/main/java/com/example/androidmessageapp/shell/ShellActivity.java` |
| Sửa | `app/src/androidTest/java/com/example/androidmessageapp/chat/ChatActionMenuAndroidTest.java` |
| Sửa | `app/src/androidTest/java/com/example/androidmessageapp/chat/ChatActionPopupAndroidTest.java` |
| Sửa | `app/src/androidTest/java/com/example/androidmessageapp/chat/ChatWindowAndroidTest.java` |
| Sửa | `app/src/androidTest/java/com/example/androidmessageapp/n4/N4UiJourneyInstrumentedTest.java` |
| Sửa | `app/src/chatHostTest/java/com/example/androidmessageapp/chat/ChatHostTestApplication.java` |
| Sửa | `app/src/chatHostTest/java/com/example/androidmessageapp/chat/DeviceChatHostAndroidTest.java` |
| Sửa | `app/src/chatHostTest/java/com/example/androidmessageapp/chat/IdentityRouteAndroidTest.java` |
| Thêm | `app/src/chatHostTest/java/com/example/androidmessageapp/chat/MessyScreenAndroidTest.java` |
| Sửa | `app/src/chatHostTest/java/com/example/androidmessageapp/shell/ProductionNavigationAndroidTest.java` |
| Sửa | `app/src/main/AndroidManifest.xml` |
| Sửa | `app/src/main/java/com/example/androidmessageapp/data/local/entity/ConversationEntity.java` |
| Sửa | `app/src/main/java/com/example/androidmessageapp/data/local/entity/ConversationMemberEntity.java` |
| Sửa | `app/src/main/java/com/example/androidmessageapp/data/local/entity/FriendEntity.java` |
| Sửa | `app/src/main/java/com/example/androidmessageapp/data/local/entity/FriendRequestEntity.java` |
| Sửa | `app/src/main/java/com/example/androidmessageapp/data/local/entity/MessageEntity.java` |
| Sửa | `app/src/main/java/com/example/androidmessageapp/data/local/entity/UserEntity.java` |
| Sửa | `app/src/main/java/com/example/androidmessageapp/domain/model/User.java` |
| Sửa | `app/src/main/java/com/example/androidmessageapp/shell/ProductionChatNavigation.java` |
| Sửa | `app/src/main/res/drawable/ic_launcher_background.xml` |
| Sửa | `app/src/main/res/drawable/ic_launcher_foreground.xml` |
| Sửa | `app/src/main/res/mipmap-hdpi/ic_launcher.webp` |
| Sửa | `app/src/main/res/mipmap-hdpi/ic_launcher_round.webp` |
| Sửa | `app/src/main/res/mipmap-mdpi/ic_launcher.webp` |
| Sửa | `app/src/main/res/mipmap-mdpi/ic_launcher_round.webp` |
| Sửa | `app/src/main/res/mipmap-xhdpi/ic_launcher.webp` |
| Sửa | `app/src/main/res/mipmap-xhdpi/ic_launcher_round.webp` |
| Sửa | `app/src/main/res/mipmap-xxhdpi/ic_launcher.webp` |
| Sửa | `app/src/main/res/mipmap-xxhdpi/ic_launcher_round.webp` |
| Sửa | `app/src/main/res/mipmap-xxxhdpi/ic_launcher.webp` |
| Sửa | `app/src/main/res/mipmap-xxxhdpi/ic_launcher_round.webp` |
| Sửa | `app/src/main/res/values/strings.xml` |
