# Sổ kiểm tra toàn bộ 114 file mới + 2 file sửa

> **Snapshot lịch sử (08/12/2026).** Các mục `README_N4.md` phản ánh file lúc review; file đã bị người dùng xóa có chủ đích, không khôi phục. Hướng dẫn hiện hành: [README gốc](../../README.md), [ARCHITECTURE](../ARCHITECTURE.md).

Snapshot SHA-256 được lấy ở đầu đợt Final QA trong app/build/n4-final-qa/files-before.json. Bảng bao phủ đúng 116 file đầu vào; review source/XML/tài liệu kết hợp compile, JVM consumer tests và Android Lint. Không đồng nhất static review với kiểm thử UI/media thực tế. Cột thay đổi chỉ so với đầu QA, không so với HEAD.

| # | File | Mục đích / nội dung đã kiểm | Trong QA |
|---:|---|---|---|
| 1 | `README_N4.md` | Tài liệu/check script N4: đối chiếu phạm vi, build, phụ thuộc, API và giới hạn nghiệm thu. | Đã sửa |
| 2 | `app/src/androidTest/java/com/example/androidmessageapp/n4/N4LifecycleInstrumentedTest.java` | Test Android lifecycle/rotation/phân quyền; biên dịch riêng, kết quả chạy thiết bị báo tách biệt. | Đã sửa |
| 3 | `app/src/debug/AndroidManifest.xml` | Demo debug: fake transport/media/session, launcher riêng; kiểm không đóng gói release. | Không sửa |
| 4 | `app/src/debug/assets/n4/fixtures.json` | Fixture Việt: đối chiếu DTO, vai trò, hidden/unread, poll, call state; tách release. | Không sửa |
| 5 | `app/src/debug/java/com/example/androidmessageapp/feature/n4/demo/FakeHttpTransport.java` | Demo debug: fake transport/media/session, launcher riêng; kiểm không đóng gói release. | Không sửa |
| 6 | `app/src/debug/java/com/example/androidmessageapp/feature/n4/demo/FakeMediaEngine.java` | Demo debug: fake transport/media/session, launcher riêng; kiểm không đóng gói release. | Không sửa |
| 7 | `app/src/debug/java/com/example/androidmessageapp/feature/n4/demo/FakeRealtimeClient.java` | Demo debug: fake transport/media/session, launcher riêng; kiểm không đóng gói release. | Không sửa |
| 8 | `app/src/debug/java/com/example/androidmessageapp/feature/n4/demo/N4DemoActivity.java` | Demo debug: fake transport/media/session, launcher riêng; kiểm không đóng gói release. | Đã sửa |
| 9 | `app/src/debug/res/values/n4_demo_strings.xml` | Demo debug: fake transport/media/session, launcher riêng; kiểm không đóng gói release. | Không sửa |
| 10 | `app/src/main/java/com/example/androidmessageapp/feature/calls/core/CallController.java` | Core/composition calls: dedup, validation, idempotency, injection và quyền sở hữu. | Đã sửa |
| 11 | `app/src/main/java/com/example/androidmessageapp/feature/calls/core/NegotiationWindow.java` | Core/composition calls: dedup, validation, idempotency, injection và quyền sở hữu. | Không sửa |
| 12 | `app/src/main/java/com/example/androidmessageapp/feature/calls/core/SignalRules.java` | Core/composition calls: dedup, validation, idempotency, injection và quyền sở hữu. | Không sửa |
| 13 | `app/src/main/java/com/example/androidmessageapp/feature/calls/data/CallRepository.java` | Data calls: method/path/body/envelope/cursor, cancellation và không auto retry write. | Đã sửa |
| 14 | `app/src/main/java/com/example/androidmessageapp/feature/calls/media/MediaEngine.java` | WebRTC: quyền, executor, SDP/ICE generation, renderer/capture và cleanup native. | Không sửa |
| 15 | `app/src/main/java/com/example/androidmessageapp/feature/calls/media/WebRtcMediaEngine.java` | WebRTC: quyền, executor, SDP/ICE generation, renderer/capture và cleanup native. | Đã sửa |
| 16 | `app/src/main/java/com/example/androidmessageapp/feature/calls/model/Call.java` | DTO calls: required/null/type, identity, version và immutable snapshot. | Đã sửa |
| 17 | `app/src/main/java/com/example/androidmessageapp/feature/calls/model/IceConfiguration.java` | DTO calls: required/null/type, identity, version và immutable snapshot. | Không sửa |
| 18 | `app/src/main/java/com/example/androidmessageapp/feature/calls/platform/CallNotifications.java` | Call Android: GET xác minh push, notification dedup, service permission/lifecycle. | Không sửa |
| 19 | `app/src/main/java/com/example/androidmessageapp/feature/calls/platform/N4CallService.java` | Call Android: GET xác minh push, notification dedup, service permission/lifecycle. | Đã sửa |
| 20 | `app/src/main/java/com/example/androidmessageapp/feature/calls/platform/VerifiedIncomingCalls.java` | Call Android: GET xác minh push, notification dedup, service permission/lifecycle. | Không sửa |
| 21 | `app/src/main/java/com/example/androidmessageapp/feature/calls/ui/CallHistoryAdapter.java` | UI/MVVM calls: state, role, callback trễ, rotation, DiffUtil, accessibility và lifecycle. | Không sửa |
| 22 | `app/src/main/java/com/example/androidmessageapp/feature/calls/ui/CallHistoryScreen.java` | UI/MVVM calls: state, role, callback trễ, rotation, DiffUtil, accessibility và lifecycle. | Không sửa |
| 23 | `app/src/main/java/com/example/androidmessageapp/feature/calls/ui/CallHistoryViewModel.java` | UI/MVVM calls: state, role, callback trễ, rotation, DiffUtil, accessibility và lifecycle. | Đã sửa |
| 24 | `app/src/main/java/com/example/androidmessageapp/feature/calls/ui/CallScreen.java` | UI/MVVM calls: state, role, callback trễ, rotation, DiffUtil, accessibility và lifecycle. | Đã sửa |
| 25 | `app/src/main/java/com/example/androidmessageapp/feature/calls/ui/CallStartViewModel.java` | UI/MVVM calls: state, role, callback trễ, rotation, DiffUtil, accessibility và lifecycle. | Không sửa |
| 26 | `app/src/main/java/com/example/androidmessageapp/feature/conversations/data/ConversationRepository.java` | Data conversations: method/path/body/envelope/cursor, cancellation và không auto retry write. | Đã sửa |
| 27 | `app/src/main/java/com/example/androidmessageapp/feature/conversations/ui/ConversationAdapter.java` | UI/MVVM conversations: state, role, callback trễ, rotation, DiffUtil, accessibility và lifecycle. | Đã sửa |
| 28 | `app/src/main/java/com/example/androidmessageapp/feature/conversations/ui/ConversationsScreen.java` | UI/MVVM conversations: state, role, callback trễ, rotation, DiffUtil, accessibility và lifecycle. | Đã sửa |
| 29 | `app/src/main/java/com/example/androidmessageapp/feature/conversations/ui/ConversationsViewModel.java` | UI/MVVM conversations: state, role, callback trễ, rotation, DiffUtil, accessibility và lifecycle. | Đã sửa |
| 30 | `app/src/main/java/com/example/androidmessageapp/feature/groups/data/GroupRepository.java` | Data groups: method/path/body/envelope/cursor, cancellation và không auto retry write. | Đã sửa |
| 31 | `app/src/main/java/com/example/androidmessageapp/feature/groups/data/PeopleSource.java` | Data groups: method/path/body/envelope/cursor, cancellation và không auto retry write. | Không sửa |
| 32 | `app/src/main/java/com/example/androidmessageapp/feature/groups/ui/CreateGroupActivity.java` | UI/MVVM groups: state, role, callback trễ, rotation, DiffUtil, accessibility và lifecycle. | Đã sửa |
| 33 | `app/src/main/java/com/example/androidmessageapp/feature/groups/ui/CreateGroupViewModel.java` | UI/MVVM groups: state, role, callback trễ, rotation, DiffUtil, accessibility và lifecycle. | Đã sửa |
| 34 | `app/src/main/java/com/example/androidmessageapp/feature/groups/ui/GroupScreen.java` | UI/MVVM groups: state, role, callback trễ, rotation, DiffUtil, accessibility và lifecycle. | Đã sửa |
| 35 | `app/src/main/java/com/example/androidmessageapp/feature/groups/ui/GroupViewModel.java` | UI/MVVM groups: state, role, callback trễ, rotation, DiffUtil, accessibility và lifecycle. | Đã sửa |
| 36 | `app/src/main/java/com/example/androidmessageapp/feature/groups/ui/MemberAdapter.java` | UI/MVVM groups: state, role, callback trễ, rotation, DiffUtil, accessibility và lifecycle. | Không sửa |
| 37 | `app/src/main/java/com/example/androidmessageapp/feature/groups/ui/PeopleAdapter.java` | UI/MVVM groups: state, role, callback trễ, rotation, DiffUtil, accessibility và lifecycle. | Đã sửa |
| 38 | `app/src/main/java/com/example/androidmessageapp/feature/groups/ui/PeopleDialog.java` | UI/MVVM groups: state, role, callback trễ, rotation, DiffUtil, accessibility và lifecycle. | Đã sửa |
| 39 | `app/src/main/java/com/example/androidmessageapp/feature/groups/ui/PeopleViewModel.java` | UI/MVVM groups: state, role, callback trễ, rotation, DiffUtil, accessibility và lifecycle. | Đã sửa |
| 40 | `app/src/main/java/com/example/androidmessageapp/feature/n4/N4Feature.java` | Core/composition n4: dedup, validation, idempotency, injection và quyền sở hữu. | Đã sửa |
| 41 | `app/src/main/java/com/example/androidmessageapp/feature/n4/N4Graph.java` | Core/composition n4: dedup, validation, idempotency, injection và quyền sở hữu. | Không sửa |
| 42 | `app/src/main/java/com/example/androidmessageapp/feature/n4/core/EventDeduplicator.java` | Core/composition n4: dedup, validation, idempotency, injection và quyền sở hữu. | Không sửa |
| 43 | `app/src/main/java/com/example/androidmessageapp/feature/n4/core/IdempotentOperation.java` | Core/composition n4: dedup, validation, idempotency, injection và quyền sở hữu. | Không sửa |
| 44 | `app/src/main/java/com/example/androidmessageapp/feature/n4/core/InputRules.java` | Core/composition n4: dedup, validation, idempotency, injection và quyền sở hữu. | Không sửa |
| 45 | `app/src/main/java/com/example/androidmessageapp/feature/n4/data/Json.java` | Data n4: method/path/body/envelope/cursor, cancellation và không auto retry write. | Không sửa |
| 46 | `app/src/main/java/com/example/androidmessageapp/feature/n4/data/N4Api.java` | Data n4: method/path/body/envelope/cursor, cancellation và không auto retry write. | Đã sửa |
| 47 | `app/src/main/java/com/example/androidmessageapp/feature/n4/data/N4Events.java` | Data n4: method/path/body/envelope/cursor, cancellation và không auto retry write. | Đã sửa |
| 48 | `app/src/main/java/com/example/androidmessageapp/feature/n4/model/Activity.java` | DTO n4: required/null/type, identity, version và immutable snapshot. | Không sửa |
| 49 | `app/src/main/java/com/example/androidmessageapp/feature/n4/model/Conversation.java` | DTO n4: required/null/type, identity, version và immutable snapshot. | Không sửa |
| 50 | `app/src/main/java/com/example/androidmessageapp/feature/n4/model/Member.java` | DTO n4: required/null/type, identity, version và immutable snapshot. | Không sửa |
| 51 | `app/src/main/java/com/example/androidmessageapp/feature/n4/model/Page.java` | DTO n4: required/null/type, identity, version và immutable snapshot. | Không sửa |
| 52 | `app/src/main/java/com/example/androidmessageapp/feature/n4/model/Poll.java` | DTO n4: required/null/type, identity, version và immutable snapshot. | Đã sửa |
| 53 | `app/src/main/java/com/example/androidmessageapp/feature/n4/model/Roles.java` | DTO n4: required/null/type, identity, version và immutable snapshot. | Không sửa |
| 54 | `app/src/main/java/com/example/androidmessageapp/feature/n4/model/UserPublic.java` | DTO n4: required/null/type, identity, version và immutable snapshot. | Không sửa |
| 55 | `app/src/main/java/com/example/androidmessageapp/feature/n4/ui/Avatar.java` | UI/MVVM n4: state, role, callback trễ, rotation, DiffUtil, accessibility và lifecycle. | Không sửa |
| 56 | `app/src/main/java/com/example/androidmessageapp/feature/n4/ui/N4Activity.java` | UI/MVVM n4: state, role, callback trễ, rotation, DiffUtil, accessibility và lifecycle. | Đã sửa |
| 57 | `app/src/main/java/com/example/androidmessageapp/feature/n4/ui/N4Screen.java` | UI/MVVM n4: state, role, callback trễ, rotation, DiffUtil, accessibility và lifecycle. | Không sửa |
| 58 | `app/src/main/java/com/example/androidmessageapp/feature/n4/ui/N4ViewModel.java` | UI/MVVM n4: state, role, callback trễ, rotation, DiffUtil, accessibility và lifecycle. | Đã sửa |
| 59 | `app/src/main/java/com/example/androidmessageapp/feature/n4/ui/N4ViewModelFactory.java` | UI/MVVM n4: state, role, callback trễ, rotation, DiffUtil, accessibility và lifecycle. | Đã sửa |
| 60 | `app/src/main/java/com/example/androidmessageapp/feature/n4/ui/Ui.java` | UI/MVVM n4: state, role, callback trễ, rotation, DiffUtil, accessibility và lifecycle. | Không sửa |
| 61 | `app/src/main/java/com/example/androidmessageapp/feature/polls/data/PollRepository.java` | Data polls: method/path/body/envelope/cursor, cancellation và không auto retry write. | Đã sửa |
| 62 | `app/src/main/java/com/example/androidmessageapp/feature/polls/ui/CreatePollScreen.java` | UI/MVVM polls: state, role, callback trễ, rotation, DiffUtil, accessibility và lifecycle. | Đã sửa |
| 63 | `app/src/main/java/com/example/androidmessageapp/feature/polls/ui/CreatePollViewModel.java` | UI/MVVM polls: state, role, callback trễ, rotation, DiffUtil, accessibility và lifecycle. | Đã sửa |
| 64 | `app/src/main/java/com/example/androidmessageapp/feature/polls/ui/PollOptionAdapter.java` | UI/MVVM polls: state, role, callback trễ, rotation, DiffUtil, accessibility và lifecycle. | Đã sửa |
| 65 | `app/src/main/java/com/example/androidmessageapp/feature/polls/ui/PollScreen.java` | UI/MVVM polls: state, role, callback trễ, rotation, DiffUtil, accessibility và lifecycle. | Đã sửa |
| 66 | `app/src/main/java/com/example/androidmessageapp/feature/polls/ui/PollViewModel.java` | UI/MVVM polls: state, role, callback trễ, rotation, DiffUtil, accessibility và lifecycle. | Đã sửa |
| 67 | `app/src/main/java/com/example/androidmessageapp/foundation/contracts/ApiError.java` | Port/POJO chung đã duyệt; kiểm chữ ký, cancellation, DTO/route; cần N3/N5 chốt typed event/error Mốc 0. | Không sửa |
| 68 | `app/src/main/java/com/example/androidmessageapp/foundation/contracts/AttachmentGateway.java` | Port/POJO chung đã duyệt; kiểm chữ ký, cancellation, DTO/route; cần N3/N5 chốt typed event/error Mốc 0. | Không sửa |
| 69 | `app/src/main/java/com/example/androidmessageapp/foundation/contracts/CallEntry.java` | Port/POJO chung đã duyệt; kiểm chữ ký, cancellation, DTO/route; cần N3/N5 chốt typed event/error Mốc 0. | Không sửa |
| 70 | `app/src/main/java/com/example/androidmessageapp/foundation/contracts/Callback.java` | Port/POJO chung đã duyệt; kiểm chữ ký, cancellation, DTO/route; cần N3/N5 chốt typed event/error Mốc 0. | Không sửa |
| 71 | `app/src/main/java/com/example/androidmessageapp/foundation/contracts/HttpTransport.java` | Port/POJO chung đã duyệt; kiểm chữ ký, cancellation, DTO/route; cần N3/N5 chốt typed event/error Mốc 0. | Không sửa |
| 72 | `app/src/main/java/com/example/androidmessageapp/foundation/contracts/IncomingCallHandler.java` | Port/POJO chung đã duyệt; kiểm chữ ký, cancellation, DTO/route; cần N3/N5 chốt typed event/error Mốc 0. | Không sửa |
| 73 | `app/src/main/java/com/example/androidmessageapp/foundation/contracts/Navigator.java` | Port/POJO chung đã duyệt; kiểm chữ ký, cancellation, DTO/route; cần N3/N5 chốt typed event/error Mốc 0. | Không sửa |
| 74 | `app/src/main/java/com/example/androidmessageapp/foundation/contracts/RealtimeClient.java` | Port/POJO chung đã duyệt; kiểm chữ ký, cancellation, DTO/route; cần N3/N5 chốt typed event/error Mốc 0. | Không sửa |
| 75 | `app/src/main/java/com/example/androidmessageapp/foundation/contracts/Route.java` | Port/POJO chung đã duyệt; kiểm chữ ký, cancellation, DTO/route; cần N3/N5 chốt typed event/error Mốc 0. | Không sửa |
| 76 | `app/src/main/java/com/example/androidmessageapp/foundation/contracts/RouteRegistry.java` | Port/POJO chung đã duyệt; kiểm chữ ký, cancellation, DTO/route; cần N3/N5 chốt typed event/error Mốc 0. | Không sửa |
| 77 | `app/src/main/java/com/example/androidmessageapp/foundation/contracts/SessionProvider.java` | Port/POJO chung đã duyệt; kiểm chữ ký, cancellation, DTO/route; cần N3/N5 chốt typed event/error Mốc 0. | Không sửa |
| 78 | `app/src/main/java/com/example/androidmessageapp/foundation/contracts/Subscription.java` | Port/POJO chung đã duyệt; kiểm chữ ký, cancellation, DTO/route; cần N3/N5 chốt typed event/error Mốc 0. | Không sửa |
| 79 | `app/src/main/res/drawable/n4_avatar_background.xml` | Vector/shape native, hệ icon 24dp và màu/tint resource theo theme. | Không sửa |
| 80 | `app/src/main/res/drawable/n4_ic_back.xml` | Vector/shape native, hệ icon 24dp và màu/tint resource theo theme. | Không sửa |
| 81 | `app/src/main/res/drawable/n4_ic_call.xml` | Vector/shape native, hệ icon 24dp và màu/tint resource theo theme. | Không sửa |
| 82 | `app/src/main/res/drawable/n4_ic_close.xml` | Vector/shape native, hệ icon 24dp và màu/tint resource theo theme. | Không sửa |
| 83 | `app/src/main/res/drawable/n4_ic_group.xml` | Vector/shape native, hệ icon 24dp và màu/tint resource theo theme. | Không sửa |
| 84 | `app/src/main/res/drawable/n4_ic_mic.xml` | Vector/shape native, hệ icon 24dp và màu/tint resource theo theme. | Không sửa |
| 85 | `app/src/main/res/drawable/n4_ic_more.xml` | Vector/shape native, hệ icon 24dp và màu/tint resource theo theme. | Không sửa |
| 86 | `app/src/main/res/drawable/n4_ic_mute.xml` | Vector/shape native, hệ icon 24dp và màu/tint resource theo theme. | Không sửa |
| 87 | `app/src/main/res/drawable/n4_ic_person.xml` | Vector/shape native, hệ icon 24dp và màu/tint resource theo theme. | Không sửa |
| 88 | `app/src/main/res/drawable/n4_ic_pin.xml` | Vector/shape native, hệ icon 24dp và màu/tint resource theo theme. | Không sửa |
| 89 | `app/src/main/res/drawable/n4_ic_speaker.xml` | Vector/shape native, hệ icon 24dp và màu/tint resource theo theme. | Không sửa |
| 90 | `app/src/main/res/drawable/n4_ic_switch_camera.xml` | Vector/shape native, hệ icon 24dp và màu/tint resource theo theme. | Không sửa |
| 91 | `app/src/main/res/drawable/n4_ic_video.xml` | Vector/shape native, hệ icon 24dp và màu/tint resource theo theme. | Không sửa |
| 92 | `app/src/main/res/layout/n4_call_screen.xml` | XML native/ViewBinding: spacing, theme attr, touch target, IME/scroll, accessibility, RTL/overdraw. | Đã sửa |
| 93 | `app/src/main/res/layout/n4_conversation_row.xml` | XML native/ViewBinding: spacing, theme attr, touch target, IME/scroll, accessibility, RTL/overdraw. | Đã sửa |
| 94 | `app/src/main/res/layout/n4_form_screen.xml` | XML native/ViewBinding: spacing, theme attr, touch target, IME/scroll, accessibility, RTL/overdraw. | Đã sửa |
| 95 | `app/src/main/res/layout/n4_list_screen.xml` | XML native/ViewBinding: spacing, theme attr, touch target, IME/scroll, accessibility, RTL/overdraw. | Đã sửa |
| 96 | `app/src/main/res/layout/n4_option_input.xml` | XML native/ViewBinding: spacing, theme attr, touch target, IME/scroll, accessibility, RTL/overdraw. | Đã sửa |
| 97 | `app/src/main/res/layout/n4_person_row.xml` | XML native/ViewBinding: spacing, theme attr, touch target, IME/scroll, accessibility, RTL/overdraw. | Đã sửa |
| 98 | `app/src/main/res/layout/n4_poll_option_row.xml` | XML native/ViewBinding: spacing, theme attr, touch target, IME/scroll, accessibility, RTL/overdraw. | Đã sửa |
| 99 | `app/src/main/res/layout/n4_poll_screen.xml` | XML native/ViewBinding: spacing, theme attr, touch target, IME/scroll, accessibility, RTL/overdraw. | Đã sửa |
| 100 | `app/src/main/res/layout/n4_selected_chip.xml` | XML native/ViewBinding: spacing, theme attr, touch target, IME/scroll, accessibility, RTL/overdraw. | Đã sửa |
| 101 | `app/src/main/res/values/n4_colors.xml` | String/dimension/color/style riêng n4_; không ghi đè theme chung, kiểm tham chiếu bằng Lint. | Đã sửa |
| 102 | `app/src/main/res/values/n4_dimens.xml` | String/dimension/color/style riêng n4_; không ghi đè theme chung, kiểm tham chiếu bằng Lint. | Không sửa |
| 103 | `app/src/main/res/values/n4_strings.xml` | String/dimension/color/style riêng n4_; không ghi đè theme chung, kiểm tham chiếu bằng Lint. | Đã sửa |
| 104 | `app/src/main/res/values/n4_styles.xml` | String/dimension/color/style riêng n4_; không ghi đè theme chung, kiểm tham chiếu bằng Lint. | Không sửa |
| 105 | `app/src/test/java/com/example/androidmessageapp/n4/ApiConsumerContractTest.java` | JUnit/consumer test production decoder, wire, idempotency, race; đã chạy JVM. | Đã sửa |
| 106 | `app/src/test/java/com/example/androidmessageapp/n4/Fixtures.java` | JUnit/consumer test production decoder, wire, idempotency, race; đã chạy JVM. | Không sửa |
| 107 | `app/src/test/java/com/example/androidmessageapp/n4/InputAndIdentityTest.java` | JUnit/consumer test production decoder, wire, idempotency, race; đã chạy JVM. | Không sửa |
| 108 | `app/src/test/java/com/example/androidmessageapp/n4/ModelConsumerContractTest.java` | JUnit/consumer test production decoder, wire, idempotency, race; đã chạy JVM. | Đã sửa |
| 109 | `docs/n4/FILE_INVENTORY.md` | Tài liệu/check script N4: đối chiếu phạm vi, build, phụ thuộc, API và giới hạn nghiệm thu. | Đã sửa |
| 110 | `docs/n4/IMPLEMENTATION_PLAN.md` | Tài liệu/check script N4: đối chiếu phạm vi, build, phụ thuộc, API và giới hạn nghiệm thu. | Đã sửa |
| 111 | `docs/n4/INTEGRATION_PROPOSAL.md` | Tài liệu/check script N4: đối chiếu phạm vi, build, phụ thuộc, API và giới hạn nghiệm thu. | Đã sửa |
| 112 | `docs/n4/QA_REPORT.md` | Tài liệu/check script N4: đối chiếu phạm vi, build, phụ thuộc, API và giới hạn nghiệm thu. | Đã sửa |
| 113 | `docs/n4/SECURITY_HANDOFF.md` | Tài liệu/check script N4: đối chiếu phạm vi, build, phụ thuộc, API và giới hạn nghiệm thu. | Đã sửa |
| 114 | `docs/n4/verify.ps1` | Tài liệu/check script N4: đối chiếu phạm vi, build, phụ thuộc, API và giới hạn nghiệm thu. | Không sửa |
| 115 | `app/build.gradle.kts` | Cấu hình N3 đã duyệt: 4 dependency production, JSON JVM test và test fixture source set; giữ SDK/Java/AGP. | Không sửa |
| 116 | `app/src/main/AndroidManifest.xml` | Manifest N3 đã duyệt: quyền và component N4 không exported; giữ launcher và theme. | Không sửa |

## File sửa trong Final QA

- `README_N4.md`
- `app/src/androidTest/java/com/example/androidmessageapp/n4/N4LifecycleInstrumentedTest.java`
- `app/src/debug/java/com/example/androidmessageapp/feature/n4/demo/N4DemoActivity.java`
- `app/src/main/java/com/example/androidmessageapp/feature/calls/core/CallController.java`
- `app/src/main/java/com/example/androidmessageapp/feature/calls/data/CallRepository.java`
- `app/src/main/java/com/example/androidmessageapp/feature/calls/media/WebRtcMediaEngine.java`
- `app/src/main/java/com/example/androidmessageapp/feature/calls/model/Call.java`
- `app/src/main/java/com/example/androidmessageapp/feature/calls/platform/N4CallService.java`
- `app/src/main/java/com/example/androidmessageapp/feature/calls/ui/CallHistoryViewModel.java`
- `app/src/main/java/com/example/androidmessageapp/feature/calls/ui/CallScreen.java`
- `app/src/main/java/com/example/androidmessageapp/feature/conversations/data/ConversationRepository.java`
- `app/src/main/java/com/example/androidmessageapp/feature/conversations/ui/ConversationAdapter.java`
- `app/src/main/java/com/example/androidmessageapp/feature/conversations/ui/ConversationsScreen.java`
- `app/src/main/java/com/example/androidmessageapp/feature/conversations/ui/ConversationsViewModel.java`
- `app/src/main/java/com/example/androidmessageapp/feature/groups/data/GroupRepository.java`
- `app/src/main/java/com/example/androidmessageapp/feature/groups/ui/CreateGroupActivity.java`
- `app/src/main/java/com/example/androidmessageapp/feature/groups/ui/CreateGroupViewModel.java`
- `app/src/main/java/com/example/androidmessageapp/feature/groups/ui/GroupScreen.java`
- `app/src/main/java/com/example/androidmessageapp/feature/groups/ui/GroupViewModel.java`
- `app/src/main/java/com/example/androidmessageapp/feature/groups/ui/PeopleAdapter.java`
- `app/src/main/java/com/example/androidmessageapp/feature/groups/ui/PeopleDialog.java`
- `app/src/main/java/com/example/androidmessageapp/feature/groups/ui/PeopleViewModel.java`
- `app/src/main/java/com/example/androidmessageapp/feature/n4/N4Feature.java`
- `app/src/main/java/com/example/androidmessageapp/feature/n4/data/N4Api.java`
- `app/src/main/java/com/example/androidmessageapp/feature/n4/data/N4Events.java`
- `app/src/main/java/com/example/androidmessageapp/feature/n4/model/Poll.java`
- `app/src/main/java/com/example/androidmessageapp/feature/n4/ui/N4Activity.java`
- `app/src/main/java/com/example/androidmessageapp/feature/n4/ui/N4ViewModel.java`
- `app/src/main/java/com/example/androidmessageapp/feature/n4/ui/N4ViewModelFactory.java`
- `app/src/main/java/com/example/androidmessageapp/feature/polls/data/PollRepository.java`
- `app/src/main/java/com/example/androidmessageapp/feature/polls/ui/CreatePollScreen.java`
- `app/src/main/java/com/example/androidmessageapp/feature/polls/ui/CreatePollViewModel.java`
- `app/src/main/java/com/example/androidmessageapp/feature/polls/ui/PollOptionAdapter.java`
- `app/src/main/java/com/example/androidmessageapp/feature/polls/ui/PollScreen.java`
- `app/src/main/java/com/example/androidmessageapp/feature/polls/ui/PollViewModel.java`
- `app/src/main/res/layout/n4_call_screen.xml`
- `app/src/main/res/layout/n4_conversation_row.xml`
- `app/src/main/res/layout/n4_form_screen.xml`
- `app/src/main/res/layout/n4_list_screen.xml`
- `app/src/main/res/layout/n4_option_input.xml`
- `app/src/main/res/layout/n4_person_row.xml`
- `app/src/main/res/layout/n4_poll_option_row.xml`
- `app/src/main/res/layout/n4_poll_screen.xml`
- `app/src/main/res/layout/n4_selected_chip.xml`
- `app/src/main/res/values/n4_colors.xml`
- `app/src/main/res/values/n4_strings.xml`
- `app/src/test/java/com/example/androidmessageapp/n4/ApiConsumerContractTest.java`
- `app/src/test/java/com/example/androidmessageapp/n4/ModelConsumerContractTest.java`
- `docs/n4/FILE_INVENTORY.md`
- `docs/n4/IMPLEMENTATION_PLAN.md`
- `docs/n4/INTEGRATION_PROPOSAL.md`
- `docs/n4/QA_REPORT.md`
- `docs/n4/SECURITY_HANDOFF.md`

## File bổ sung trong Final QA

- `app/src/androidTest/java/com/example/androidmessageapp/n4/N4RaceInstrumentedTest.java`
- `app/src/androidTest/java/com/example/androidmessageapp/n4/N4UiJourneyInstrumentedTest.java`
- `app/src/main/res/values/n4_plurals.xml`
- `docs/n4/DEVICE_QA_REPORT.md`
- `docs/n4/FILE_REVIEW_LEDGER.md`
- `docs/n4/FINAL_QA_REVIEW.md`
- `docs/n4/LINT_FINAL_REVIEW.md`
- `docs/n4/run-device-tests.py`

Hai file tracked cấu hình giữ nguyên SHA-256 so với đầu QA. Không thay shared interface/DTO public, catalog, launcher, theme, login, Room, chat hay backend trong đợt QA. Các parser N4 được siết kiểm schema và entity identity mà không đổi wire contract.
