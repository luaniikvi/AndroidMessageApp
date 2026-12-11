# Kiểm thử N4 trên điện thoại thật — 08/12/2026

> **Báo cáo lịch sử (snapshot 08/12/2026).** Ảnh/log nằm trong `app/build/` bị Git ignore và có thể bị `clean` xóa; các mục ảnh dưới đây ghi đường dẫn thay vì hyperlink để không tạo link hỏng. Hướng dẫn hiện hành: [README gốc](../../README.md), [ARCHITECTURE](../ARCHITECTURE.md). Kết quả local này không phải nghiệm thu release.

## Kết quả cuối

Đã cài bản Debug sửa lỗi lên điện thoại của người dùng và chạy **16/16 test Android N4 PASS**, 0 failure/ignored. Lượt cuối mất 132,802 giây, log `app/build/n4-device-qa/instrumentation-final.log`. Debug/Release unsigned/test APK build PASS, 38 test JVM PASS (37 N4 + 1 baseline), Lint 0 error/29 warning/3 note. Đã mở lại N4 Demo sau kiểm thử. Phần thiết bị thứ hai được hoãn đúng yêu cầu.

Thiết bị: model 23021RAAEG, Android14/API34, màn hình1080×2400, density440, font scale1.0. Thiết bị thật kết nối ADB; không tạo/tải AVD hoặc system image trong lượt này. Không clear data, không gỡ bản ứng dụng chính, không sửa theme chung, backend, Login/Room/Chat hoặc shared interface.

## Lỗi đã phát hiện và sửa

| Lỗi | Bằng chứng trước sửa | Sửa / kiểm tra lại |
|---|---|---|
| Poll có câu hỏi200 ký tự làm biến mất toàn bộ phương án khi landscape | Test `longPollQuestionLeavesReachableOptionsInLandscape` FAIL: `Long question consumes the whole poll viewport`; screenshot không có phương án | Cho câu hỏi/status/options/voters cuộn trong một NestedScrollView. RecyclerView vẫn dùng ListAdapter; tối đa10 phương án theo contract, tắt nested scrolling của list. Nút đóng cố định. Test chiều cao và cuộn tới phương án PASS. |
| Nút Back trắng trên nền Light Mode | Ảnh Light Mode và vector trắng chưa có tint của toolbar | Thêm navigationIconTint=colorOnSurface trong3 layout N4. Gallery assert màu và ảnh Light/Dark PASS. |
| Status/navigation icons tối trên màn gọi nền tối khi app ở Light Mode | Ảnh màn StartCall Light Mode có icon hệ thống khó đọc | Chỉ chỉnh system bars của window gọi sang icon sáng, bỏ contrast scrim của navigation bar. Không đổi theme chung. Assertion và ảnh StartCall AUDIO/VIDEO Light/Dark PASS. |

Các ảnh đầu tiên có một số frame đang trong transition. Đây là thời điểm lấy ảnh của test, chưa phải bằng chứng layout bị nghiêng/cắt cố định. Test được đổi sang đợi idle và900ms trước chụp; ảnh cuối không chỉnh sửa pixel.

## Những trường hợp đã chạy

| Nhóm | Số bài | Nội dung |
|---|---:|---|
| N4LifecycleInstrumentedTest | 3 | MEMBER tải đủ members trước khi assert không có quyền quản lý; rotate giữ graph/controller/ListAdapter; question và từng option giữ riêng sau recreate. |
| N4RaceInstrumentedTest | 6 | End dừng media spy trước HTTP response; stale service destroy; permission loss dùng reason hợp đồng; stale accept không mở media; removed conversation và callback trễ; room denied/late members; ref-count lease/late ACK. |
| N4UiJourneyInstrumentedTest | 7 | Search/rỗng/validation/hidden; chọn2 người/tạo nhóm/keyboard/rotate; tạo poll/vote/confirm close; picker chọn/cancel đúng một lần; incoming reject không có media consent; poll dài landscape; gallery Light/Dark/landscape. |

Gallery có Conversations, Group OWNER/ADMIN/MEMBER, poll mở/đóng, CallHistory, Picker và màn bắt đầu AUDIO/VIDEO. Giao diện đi qua Activity/ViewModel/repository thật nhưng transport và media của Demo là fake. Tạo nhóm/poll chỉ sửa fixture trong bộ nhớ, không truy cập Room hay production backend.

Bàn phím: trên điện thoại hiện tại nút Tạo nhóm vẫn nằm trên IME, assertion vị trí PASS. Không thay font/keyboard/theme hệ thống. Light/Dark được đặt tạm ở phạm vi app trong test và khôi phục sau test.

## Chạy lại trên thiết bị

Lúc đầu máy từ chối APK test (`INSTALL_FAILED_USER_RESTRICTED`) và ADB input (`INJECT_EVENTS`). Người dùng đã tự chấp nhận cài đặt và bật quyền USB security. Không cấp/bypass quyền bằng code N4. Một lượt bị dừng có log `Process crashed` do chủ động force-stop test bị chặn khởi chạy; không tính đây là crash sản phẩm hoặc lượt PASS.

Xiaomi còn chặn launch ban đầu từ background của ActivityScenario. Helper dưới đây chỉ mở **N4 Demo launcher** qua ADB khi một UI test đang chờ. Không đổi app-op, exported, auth hoặc permission; không thao tác app cá nhân khác. Gallery mở route từ Activity đang foreground theo luồng bình thường.

```powershell
.\gradlew.bat :app:assembleDebug :app:assembleDebugAndroidTest :app:testDebugUnitTest :app:lintDebug :app:assembleRelease --max-workers=2 --console=plain
D:\Android\Sdk\platform-tools\adb.exe install -r app\build\outputs\apk\debug\app-debug.apk
D:\Android\Sdk\platform-tools\adb.exe install -r -t app\build\outputs\apk\androidTest\debug\app-debug-androidTest.apk
python docs/n4/run-device-tests.py --adb D:\Android\Sdk\platform-tools\adb.exe
```

Helper tự chọn khi có đúng một thiết bị authorized. Nếu có nhiều máy, truyền `--serial`. Khi test đang chạy, để điện thoại mở khóa và tránh thao tác đồng thời.

## APK, log và ảnh

- Debug đã cài trên điện thoại: `app/build/outputs/apk/debug/app-debug.apk`.
- Debug SHA-256: `462fc60dd6882eebb1caa325d122712eb31c195b44ac4166875f93faa0badf6b`.
- Release unsigned: `app/build/outputs/apk/release/app-release-unsigned.apk`.
- Release SHA-256: `40eabca3dd6e6374c65d4d4994494479ccb9241c6067907ad82c3f0384291efa`.
- Build/unit/lint log: `app/build/n4-device-qa/verify-fixed.log`.
- Test cuối: `app/build/n4-device-qa/instrumentation-final.log`.
- Test hồi quy FAIL trước layout fix: `app/build/n4-device-qa/ui-N4UiJourneyInstrumentedTest-longPollQuestionLeavesReachableOptionsInLandscape.log`.
- Ảnh cuối: `app/build/n4-device-qa/screenshots/after/n4-device-qa/` (39PNG, khoảng4MiB, gồm trước/sau thao tác).
- Ảnh trước sửa: `app/build/n4-device-qa/screenshots/poll-long-landscape-before.png`, `light-poll-before.png`, `light-call-before.png`.

Ảnh và log nằm trong build output được Git ignore, giữ local; Gradle clean sẽ xóa các artifact này.

Một số ảnh cuối:

| Kiểm tra | Ảnh |
|---|---|
| Poll Light Mode, Back có tương phản | `../../app/build/n4-device-qa/screenshots/after/n4-device-qa/light-04-PollDetails.png` |
| Poll Dark Mode | `../../app/build/n4-device-qa/screenshots/after/n4-device-qa/dark-04-PollDetails.png` |
| Poll dài, cuộn tới phương án landscape | `../../app/build/n4-device-qa/screenshots/after/n4-device-qa/poll-long-options-reachable.png` |
| Màn gọi nền tối trong Light Mode | `../../app/build/n4-device-qa/screenshots/after/n4-device-qa/light-09-StartCall-VIDEO.png` |
| Incoming mô phỏng | `../../app/build/n4-device-qa/screenshots/after/n4-device-qa/incoming-call-demo.png` |

## RAM, hiệu năng và giới hạn

Snapshot `dumpsys meminfo` ở Demo Hub sau test: TOTAL PSS88859KiB (khoảng86,8MiB), RSS204888KiB, Activities1, WebViews0. Đây là một snapshot, không phải phép đo leak khi chạy lâu hoặc media thật.

`gfxinfo` mới có7 frame khởi động,4 janky, percentile bị chi phối cold start. Mẫu này không đủ để đánh giá scrolling/FPS toàn app; không kết luận animation không lag. Raw metrics tại `meminfo-demo-hub.txt`, `gfxinfo-demo-hub.txt`. Chưa chạy profiler dài hạn, font200%, tất cả phiên bảnAndroid hoặc mọi audio route.

Không thử gọi hai máy, âm thanh/video thật, TURN relay, FCM provider thật, revoke session từ backend hoặc upload ảnh thật. Native notification đã hiển thị từ payload demo; điều đó không chứng minh FCM và signaling production. Các blocker N1/N2/N3/N5 trong SECURITY_HANDOFF.md vẫn còn.

## File thuộc lượt sửa trên thiết bị

Source sửa: `feature/calls/ui/CallScreen.java`; `res/layout/n4_list_screen.xml`, `n4_form_screen.xml`, `n4_poll_screen.xml`.

Tạo test `N4UiJourneyInstrumentedTest.java`, helper `docs/n4/run-device-tests.py`, báo cáo này; cập nhật README_N4 và tài liệu QA/file inventory. Không thêm dependency. `.idea/deploymentTargetSelector.xml` đã thay đổi từ trước khi lượt test bắt đầu do thao tác Android Studio; không sửa/rollback file này.

HEAD giữ `86fc6da`; không git add/commit/push/merge/PR/upload. Không khôi phục AVD đã xóa. Gradle daemon đã dừng sau build.
