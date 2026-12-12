# Lint — trạng thái 12/12 đêm (UI-05)

## Kết quả

| Chỉ số | Trước | Sau |
| --- | --- | --- |
| Error | 0 | **0** |
| Warning | 104 | **26** |
| Hint | 3 | 3 |

`.\gradlew.bat :app:lintDebug` → `BUILD SUCCESSFUL`, `app/build/reports/lint-results-debug.xml`
có `Warning=26`, `Hint=3`, không có `Error`.

## Phân bố 26 cảnh báo còn lại

| ID | Số | Vị trí | Đánh giá |
| --- | --- | --- | --- |
| `UnusedResources` | 6 | tài nguyên chưa dùng | housekeeping, không ảnh hưởng chạy |
| `HardcodedText` | 6 | `app/src/debug/res/layout/server_chat_activity.xml` | **chỉ bản debug** |
| `ApplySharedPref` | 3 | `app/src/debug/.../ServerChatViewModel.java` | **chỉ bản debug** |
| `ButtonStyle` | 3 | layout | style nhất quán, không lỗi |
| `SimilarGradleDependency` | 3 | version catalog | housekeeping |
| `NewerVersionAvailable` / `GradleDependency` | 4 | dependency | không nâng hàng loạt (SEC-08) |
| `SetTextI18n`, `NotifyDataSetChanged` | 2 | `app/src/debug/.../ServerChatActivity.java` | **chỉ bản debug** |
| `Overdraw`, `UseTomlInstead` | 2 | — | hiệu năng nhẹ / housekeeping |

**Điểm quan trọng:** toàn bộ cảnh báo thuộc nhóm ảnh hưởng luồng thật (`HardcodedText`,
`ApplySharedPref`, `SetTextI18n`, `NotifyDataSetChanged`) đều nằm trong `app/src/debug/`, và
`SEC-06` đã chứng minh bằng `aapt2` là các lớp demo/fixture **không** vào APK release. Vì vậy chúng
không phải rủi ro cho bản giao.

## Không sửa vì lý do có chủ đích

- `ApplySharedPref` trong demo debug: giữ `commit()` để test xác định thứ tự ghi; đổi sang `apply()`
  sẽ làm test debug chập chờn mà không cải thiện bản release.
- `NewerVersionAvailable` / `GradleDependency`: `SEC-08` chốt chỉ nâng bản có advisory thực tế, không
  nâng hàng loạt.
- `UnusedResources`: xóa cần rà từng resource; để lại không ảnh hưởng (R8 đã shrink release).

## Cách kiểm lại

```powershell
$env:JAVA_HOME='C:\Program Files\Java\jdk-25.0.5.1'
.\gradlew.bat :app:lintDebug
# đọc app\build\reports\lint-results-debug.xml
```
