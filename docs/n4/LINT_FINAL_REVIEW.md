# Phân tích đầy đủ Lint — Final QA N4

Nguồn: SARIF trước QA được chụp trước sửa source và SARIF sinh bởi lượt verify cuối. Có 52 warning + 3 hint trước QA; 29 warning + 3 hint sau QA; 0 error. Không SuppressLint, baseline Lint, disable detector hoặc nâng phiên bản để giảm số lượng.

| Phân loại | Warning trước | Warning sau |
|---|---:|---:|
| Security | 0 | 0 |
| Performance | 6 | 0 |
| Accessibility | 8 | 6 |
| Lifecycle | 0 | 0 |
| Deprecated API | 0 | 0 |
| Resource | 28 | 13 |
| Code quality | 10 | 10 |

Security/Lifecycle/Deprecated API = 0 là kết quả detector, không phải chứng nhận source không có rủi ro. Các lỗi lifecycle/race được review riêng trong FINAL_QA_REVIEW.md. Compiler vẫn có deprecation note ở AudioManager API 30 fallback/WebRTC callback tương thích; không tắt kiểm tra.

## Từng cảnh báo gốc (52 warning và 3 hint)

Vị trí/dòng trong bảng là trước QA. Gợi ý version chỉ là thông báo cập nhật, không phải kết luận dependency có lỗ hổng.

| # | Mức | Rule / loại | Vị trí trước QA | Nội dung | Xử lý / chủ sở hữu |
|---:|---|---|---|---|---|
| 1 | warning | AndroidGradlePluginVersion / Code quality | `gradle/libs.versions.toml:2` | A newer version of com.android.application than 9.5.2 is available: 9.5.3 | Giữ, chuyển N3: file baseline ngoài quyền N4; không sửa để giảm số cảnh báo. |
| 2 | warning | GradleDependency / Code quality | `app/build.gradle.kts:49` | A newer version of androidx.lifecycle:lifecycle-livedata than 2.10.0 is available: 2.11.1 | Giữ: dependency đã resolve/build; không tự nâng version trong Final QA. |
| 3 | warning | GradleDependency / Code quality | `app/build.gradle.kts:50` | A newer version of androidx.lifecycle:lifecycle-viewmodel than 2.10.0 is available: 2.11.1 | Giữ: dependency đã resolve/build; không tự nâng version trong Final QA. |
| 4 | warning | NewerVersionAvailable / Code quality | `app/build.gradle.kts:53` | A newer version of org.json:json than 20250517 is available: 20260814 | Giữ: dependency đã resolve/build; không tự nâng version trong Final QA. |
| 5 | note | SimilarGradleDependency / Code quality | `gradle/libs.versions.toml:25` | There are multiple dependencies org.projectlombok:lombok but with different version | Giữ, chuyển N3: file baseline ngoài quyền N4; không sửa để giảm số cảnh báo. |
| 6 | note | SimilarGradleDependency / Code quality | `gradle/libs.versions.toml:26` | There are multiple dependencies org.projectlombok:lombok but with different version | Giữ, chuyển N3: file baseline ngoài quyền N4; không sửa để giảm số cảnh báo. |
| 7 | note | SimilarGradleDependency / Code quality | `gradle/libs.versions.toml:27` | There are multiple dependencies org.projectlombok:lombok but with different version | Giữ, chuyển N3: file baseline ngoài quyền N4; không sửa để giảm số cảnh báo. |
| 8 | warning | PluralsCandidate / Resource | `app/src/main/res/values/n4_strings.xml:93` | Formatting %d followed by words ("người"): This should probably be a plural rather than a string | Đã chuyển sang plurals; cập nhật lời đọc số lượng. |
| 9 | warning | PluralsCandidate / Resource | `app/src/main/res/values/n4_strings.xml:125` | Formatting %d followed by words ("người"): This should probably be a plural rather than a string | Đã chuyển sang plurals; cập nhật lời đọc số lượng. |
| 10 | warning | PluralsCandidate / Resource | `app/src/main/res/values/n4_strings.xml:127` | Formatting %d followed by words ("phiếu"): This should probably be a plural rather than a string | Đã chuyển sang plurals; cập nhật lời đọc số lượng. |
| 11 | warning | PluralsCandidate / Resource | `app/src/main/res/values/n4_strings.xml:201` | Formatting %d followed by words ("tin"): This should probably be a plural rather than a string | Đã chuyển sang plurals; cập nhật lời đọc số lượng. |
| 12 | warning | ObsoleteLayoutParam / Code quality | `app/src/main/res/layout/conversation_item.xml:13` | Invalid layout param in a RelativeLayout: layout_weight | Giữ, chuyển N3: file baseline ngoài quyền N4; không sửa để giảm số cảnh báo. |
| 13 | warning | Overdraw / Performance | `app/src/main/res/layout/n4_call_screen.xml:7` | Possible overdraw: Root element paints background @color/n4_call_background with a theme that also paints a background (inferred theme is @style/Theme.AndroidMessageApp) | Đã bỏ nền root trùng; window vẽ surface một lần, ripple foreground. |
| 14 | warning | Overdraw / Performance | `app/src/main/res/layout/n4_conversation_row.xml:12` | Possible overdraw: Root element paints background ?attr/selectableItemBackground with a theme that also paints a background (inferred theme is @style/Theme.AndroidMessageApp) | Đã bỏ nền root trùng; window vẽ surface một lần, ripple foreground. |
| 15 | warning | Overdraw / Performance | `app/src/main/res/layout/n4_form_screen.xml:8` | Possible overdraw: Root element paints background ?attr/colorSurface with a theme that also paints a background (inferred theme is @style/Theme.AndroidMessageApp) | Đã bỏ nền root trùng; window vẽ surface một lần, ripple foreground. |
| 16 | warning | Overdraw / Performance | `app/src/main/res/layout/n4_person_row.xml:12` | Possible overdraw: Root element paints background ?attr/selectableItemBackground with a theme that also paints a background (inferred theme is @style/Theme.AndroidMessageApp) | Đã bỏ nền root trùng; window vẽ surface một lần, ripple foreground. |
| 17 | warning | Overdraw / Performance | `app/src/main/res/layout/n4_poll_option_row.xml:10` | Possible overdraw: Root element paints background ?attr/selectableItemBackground with a theme that also paints a background (inferred theme is @style/Theme.AndroidMessageApp) | Đã bỏ nền root trùng; window vẽ surface một lần, ripple foreground. |
| 18 | warning | Overdraw / Performance | `app/src/main/res/layout/n4_poll_screen.xml:8` | Possible overdraw: Root element paints background ?attr/colorSurface with a theme that also paints a background (inferred theme is @style/Theme.AndroidMessageApp) | Đã bỏ nền root trùng; window vẽ surface một lần, ripple foreground. |
| 19 | warning | UnusedResources / Resource | `app/src/main/res/values/colors.xml:3` | The resource R.color.black appears to be unused | Giữ, chuyển N3: file baseline ngoài quyền N4; không sửa để giảm số cảnh báo. |
| 20 | warning | UnusedResources / Resource | `app/src/main/res/values/colors.xml:4` | The resource R.color.white appears to be unused | Giữ, chuyển N3: file baseline ngoài quyền N4; không sửa để giảm số cảnh báo. |
| 21 | warning | UnusedResources / Resource | `app/src/main/res/values/n4_colors.xml:6` | The resource R.color.n4_call_surface appears to be unused | Đã xóa resource dư hoặc sử dụng trong trạng thái UI có ý nghĩa. |
| 22 | warning | UnusedResources / Resource | `app/src/main/res/values/n4_strings.xml:24` | The resource R.string.n4_no_results appears to be unused | Đã xóa resource dư hoặc sử dụng trong trạng thái UI có ý nghĩa. |
| 23 | warning | UnusedResources / Resource | `app/src/main/res/values/n4_strings.xml:56` | The resource R.string.n4_members appears to be unused | Đã xóa resource dư hoặc sử dụng trong trạng thái UI có ý nghĩa. |
| 24 | warning | UnusedResources / Resource | `app/src/main/res/values/n4_strings.xml:170` | The resource R.string.n4_call_unavailable appears to be unused | Đã xóa resource dư hoặc sử dụng trong trạng thái UI có ý nghĩa. |
| 25 | warning | UnusedResources / Resource | `app/src/main/res/values/n4_strings.xml:176` | The resource R.string.n4_call_start appears to be unused | Đã xóa resource dư hoặc sử dụng trong trạng thái UI có ý nghĩa. |
| 26 | warning | UnusedResources / Resource | `app/src/main/res/values/n4_strings.xml:188` | The resource R.string.n4_cancelled appears to be unused | Đã xóa resource dư hoặc sử dụng trong trạng thái UI có ý nghĩa. |
| 27 | warning | UnusedResources / Resource | `app/src/main/res/values/n4_strings.xml:192` | The resource R.string.n4_disconnected appears to be unused | Đã xóa resource dư hoặc sử dụng trong trạng thái UI có ý nghĩa. |
| 28 | warning | UnusedResources / Resource | `app/src/main/res/values/n4_strings.xml:200` | The resource R.string.n4_avatar_desc appears to be unused | Đã xóa resource dư hoặc sử dụng trong trạng thái UI có ý nghĩa. |
| 29 | warning | UnusedResources / Resource | `app/src/main/res/values/n4_strings.xml:246` | The resource R.string.n4_unknown appears to be unused | Đã xóa resource dư hoặc sử dụng trong trạng thái UI có ý nghĩa. |
| 30 | warning | UnusedResources / Resource | `app/src/main/res/values/n4_strings.xml:256` | The resource R.string.n4_search_limit appears to be unused | Đã xóa resource dư hoặc sử dụng trong trạng thái UI có ý nghĩa. |
| 31 | warning | UnusedResources / Resource | `app/src/main/res/values/n4_strings.xml:258` | The resource R.string.n4_pending_retry appears to be unused | Đã xóa resource dư hoặc sử dụng trong trạng thái UI có ý nghĩa. |
| 32 | warning | UnusedResources / Resource | `app/src/main/res/values/strings.xml:9` | The resource R.string.hint_username appears to be unused | Giữ, chuyển N3: file baseline ngoài quyền N4; không sửa để giảm số cảnh báo. |
| 33 | warning | UnusedResources / Resource | `app/src/main/res/values/strings.xml:10` | The resource R.string.hint_password appears to be unused | Giữ, chuyển N3: file baseline ngoài quyền N4; không sửa để giảm số cảnh báo. |
| 34 | warning | UnusedResources / Resource | `app/src/main/res/values/strings.xml:11` | The resource R.string.desc_toggle_visible_password appears to be unused | Giữ, chuyển N3: file baseline ngoài quyền N4; không sửa để giảm số cảnh báo. |
| 35 | warning | UnusedResources / Resource | `app/src/main/res/drawable/toggle_password.xml:16` | The resource R.drawable.toggle_password appears to be unused | Giữ, chuyển N3: file baseline ngoài quyền N4; không sửa để giảm số cảnh báo. |
| 36 | warning | TextFields / Accessibility | `app/src/main/res/layout/addfriend_acitivity.xml:15` | The view name (@+id/etAddFriendEmail) suggests this is an e-mail address, but it does not include 'textEmail' in the inputType | Giữ, chuyển N3: file baseline ngoài quyền N4; không sửa để giảm số cảnh báo. |
| 37 | warning | TextFields / Accessibility | `app/src/main/res/layout/login_activity.xml:21` | The view name (@+id/etEmail) suggests this is an e-mail address, but it does not include 'textEmail' in the inputType | Giữ, chuyển N3: file baseline ngoài quyền N4; không sửa để giảm số cảnh báo. |
| 38 | warning | Autofill / Accessibility | `app/src/main/res/layout/addfriend_acitivity.xml:8` | Missing autofillHints attribute | Giữ, chuyển N3: file baseline ngoài quyền N4; không sửa để giảm số cảnh báo. |
| 39 | warning | UseTomlInstead / Code quality | `app/build.gradle.kts:49` | Use version catalog instead | Giữ: N3 sở hữu version catalog; đề xuất chuyển alias khi hợp nhất dependency, không sửa cấu hình chung trong QA. |
| 40 | warning | UseTomlInstead / Code quality | `app/build.gradle.kts:50` | Use version catalog instead | Giữ: N3 sở hữu version catalog; đề xuất chuyển alias khi hợp nhất dependency, không sửa cấu hình chung trong QA. |
| 41 | warning | UseTomlInstead / Code quality | `app/build.gradle.kts:51` | Use version catalog instead | Giữ: N3 sở hữu version catalog; đề xuất chuyển alias khi hợp nhất dependency, không sửa cấu hình chung trong QA. |
| 42 | warning | UseTomlInstead / Code quality | `app/build.gradle.kts:52` | Use version catalog instead | Giữ: N3 sở hữu version catalog; đề xuất chuyển alias khi hợp nhất dependency, không sửa cấu hình chung trong QA. |
| 43 | warning | UseTomlInstead / Code quality | `app/build.gradle.kts:53` | Use version catalog instead | Giữ: N3 sở hữu version catalog; đề xuất chuyển alias khi hợp nhất dependency, không sửa cấu hình chung trong QA. |
| 44 | warning | ContentDescription / Accessibility | `app/src/main/res/layout/conversation_item.xml:9` | Missing contentDescription attribute on image | Giữ, chuyển N3: file baseline ngoài quyền N4; không sửa để giảm số cảnh báo. |
| 45 | warning | HardcodedText / Resource | `app/src/main/res/layout/activity_main.xml:26` | Hardcoded string "Add friend", should use @string resource | Giữ, chuyển N3: file baseline ngoài quyền N4; không sửa để giảm số cảnh báo. |
| 46 | warning | HardcodedText / Resource | `app/src/main/res/layout/addfriend_acitivity.xml:14` | Hardcoded string "Email", should use @string resource | Giữ, chuyển N3: file baseline ngoài quyền N4; không sửa để giảm số cảnh báo. |
| 47 | warning | HardcodedText / Resource | `app/src/main/res/layout/addfriend_acitivity.xml:21` | Hardcoded string "Add", should use @string resource | Giữ, chuyển N3: file baseline ngoài quyền N4; không sửa để giảm số cảnh báo. |
| 48 | warning | HardcodedText / Resource | `app/src/main/res/layout/login_activity.xml:20` | Hardcoded string "Email", should use @string resource | Giữ, chuyển N3: file baseline ngoài quyền N4; không sửa để giảm số cảnh báo. |
| 49 | warning | HardcodedText / Resource | `app/src/main/res/layout/login_activity.xml:26` | Hardcoded string "Password", should use @string resource | Giữ, chuyển N3: file baseline ngoài quyền N4; không sửa để giảm số cảnh báo. |
| 50 | warning | HardcodedText / Resource | `app/src/main/res/layout/login_activity.xml:41` | Hardcoded string "Login", should use @string resource | Giữ, chuyển N3: file baseline ngoài quyền N4; không sửa để giảm số cảnh báo. |
| 51 | warning | HardcodedText / Resource | `app/src/main/res/layout/login_activity.xml:48` | Hardcoded string "Sign up", should use @string resource | Giữ, chuyển N3: file baseline ngoài quyền N4; không sửa để giảm số cảnh báo. |
| 52 | warning | RtlSymmetry / Accessibility | `app/src/main/res/layout/n4_conversation_row.xml:10` | When you define paddingStart you should probably also define paddingEnd for right-to-left symmetry | Đã thêm paddingEnd tương ứng. |
| 53 | warning | RtlSymmetry / Accessibility | `app/src/main/res/layout/n4_person_row.xml:10` | When you define paddingStart you should probably also define paddingEnd for right-to-left symmetry | Đã thêm paddingEnd tương ứng. |
| 54 | warning | RtlHardcoded / Accessibility | `app/src/main/res/layout/conversation_item.xml:20` | Consider replacing android:layout_marginLeft with android:layout_marginStart="15dp" to better support right-to-left layouts | Giữ, chuyển N3: file baseline ngoài quyền N4; không sửa để giảm số cảnh báo. |
| 55 | warning | RtlHardcoded / Accessibility | `app/src/main/res/layout/conversation_item.xml:31` | Consider replacing android:layout_marginLeft with android:layout_marginStart="15dp" to better support right-to-left layouts | Giữ, chuyển N3: file baseline ngoài quyền N4; không sửa để giảm số cảnh báo. |

23 warning đã xử lý: Overdraw 6, PluralsCandidate 4, UnusedResources 11, RtlSymmetry 2. Còn 21 warning trong file baseline của N3 và 8 trong app Gradle đã được duyệt (3 gợi ý version + 5 version catalog); 3 hint Lombok thuộc catalog chung.
