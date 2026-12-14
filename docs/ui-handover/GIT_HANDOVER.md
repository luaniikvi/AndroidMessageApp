# Giao nhận nhánh feat/ui-redesign

[Danh sách chính xác](GIT_ADD.txt) có 88 đường dẫn tính từ gốc repo, gồm 25 file app sửa, 50 file app mới, .gitignore, 11 Markdown và chính danh sách này. [Lý do](SOURCE_CHANGE_LOG.md). Danh sách áp dụng cho mốc audit. Không dùng lại nguyên danh sách sau khi phát triển thêm.

## Người bàn giao

Chạy thủ công trên nhánh feat/ui-redesign. Kiểm tra HEAD và trạng thái trước khi thêm. Nếu có thay đổi ngoài dự kiến hoặc index có sẵn file, kiểm tra với chủ sở hữu trước. Không đưa .idea/misc.xml đã sửa, .idea/.name chưa theo dõi, APK, output, env hoặc local.properties vào commit. Ngoại lệ trong .gitignore chỉ mở Markdown tại thư mục này.

```powershell
git branch --show-current
git rev-parse HEAD
git status --short -uall
git diff --cached --name-only
Get-Content docs/ui-handover/GIT_ADD.txt
git add --pathspec-from-file=docs/ui-handover/GIT_ADD.txt
git diff --cached --stat
git diff --cached
git diff --cached --check
git -c core.whitespace=cr-at-eol diff --cached --check
Compare-Object (Get-Content docs/ui-handover/GIT_ADD.txt) (git diff --cached --name-only)
```

Compare-Object phải trống. Đối chiếu lỗi CRLF đã biết với [kết quả](TEST_RESULTS.md), kiểm tra riêng lỗi mới nếu có. Sau khi rà nội dung và phạm vi, người phụ trách có thể chạy

```powershell
git commit -m "feat(ui): hand off Messy redesign through partial chat integration"
git push -u origin feat/ui-redesign
git rev-parse HEAD
```

Gửi mã commit mới cho người nhận. Nếu remote đã tiến lên, so lịch sử và phối hợp nhóm. Không force push.

## Người nhận

Trong bản clone của nhóm với working tree sạch, khi chưa có nhánh local dùng

```powershell
git fetch origin
git switch --track origin/feat/ui-redesign
```

Nếu đã có nhánh local dùng

```powershell
git switch feat/ui-redesign
git pull --ff-only origin feat/ui-redesign
```

So git rev-parse HEAD với mã được gửi. Đọc [README](README.md), dựng lại [bản debug](BUILD_AND_TEST_GUIDE.md) và bắt đầu từ [checkpoint](RESUME_CHECKPOINT.md). Không đưa thay đổi trực tiếp vào main.
