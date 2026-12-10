# Báo cáo mô phỏng merge và kiểm chứng tích hợp

## Cách làm an toàn

Tạo hai worktree snapshot tạm từ `origin/feat/server-domain`, chạy `git merge --no-commit --no-ff origin/feat/server-messaging`, không tạo commit. Không checkout/merge vào `main`, không sửa branch N2. Git merge của cả hai snapshot dừng trước commit và không có conflict. Thay đổi trong snapshot tạm không chép Android vào candidate N1.

## Kịch bản A — N1 candidate + N2 remote nguyên trạng

| Hạng mục | Kết quả |
|---|---|
| Git merge conflict | Không có; automatic merge thành công, no-commit |
| Dependencies/typecheck/build | `npm ci` root và N2 package, `typecheck`, `build` PASS |
| Contract/N2 isolated | N2 remote riêng: typecheck, `contracts:check`, 6 tests và PostgreSQL mode PASS |
| Runtime/HTTP/Socket.IO | Combined server 46 API N1 + N2 smoke chính PASS trên PostgreSQL; HTTP, file, poll, receipt/unread, call relay và revoke test pass |
| Long-lived call behavior | FAIL: regression giữ socket sống 31 giây kết thúc call `ENDED` thay vì `ACTIVE`; N2 gateway remote không gửi N1 signaling heartbeat |
| 16 API N2 đầy đủ | Chưa chứng minh mọi operation có provider riêng; test messaging có 6 scenario và combined flow bao phủ các chức năng trọng yếu |
| External/device | Email/FCM thật, TURN Internet, WebRTC hai thiết bị, Android backend/device NOT RUN |

Kết luận A: Git merge, build và phần lớn luồng kiểm thử không đồng nghĩa đầy đủ runtime/contract/behavior PASS. Heartbeat là blocker cụ thể.

## Kịch bản B — N1 candidate + N2 patch đề xuất trong môi trường thử nghiệm

Áp dụng patch N2 ở worktree thử nghiệm: shared host transaction/auth/error lifecycle, poll command trong cùng Tx/afterCommit, gateway heartbeat 10 giây/clear khi disconnect, test PostgreSQL cho phép DB ngẫu nhiên con trong allowlist, TypeScript NodeNext import. Các thay đổi này không đưa vào branch N1.

| Hạng mục | Kết quả |
|---|---|
| Git merge conflict | Không có; automatic merge thành công, no-commit |
| Typecheck/build | PASS |
| PostgreSQL combined HTTP + Socket.IO | PASS; 46/46 API N1 provider success và N2 messaging flow được exercised; 31-second call heartbeat regression PASS |
| Messaging-only tests/contracts | 6/6 tests, contract checks PASS trên N2 remote; root lint/typecheck/build và từng N1/N2 test suite đều PASS |
| Poll transaction/file/receipt/unread | PASS trong các kịch bản integration đã chạy, gồm rollback poll và update cursor/summary |
| Call signaling + heartbeat regression | PASS; socket còn sống >30s, timeout sweep giữ ACTIVE |
| 16 API N2 đầy đủ | Chưa tuyên bố đủ 16/16 endpoint-operation coverage; cần N2 bổ sung bảng provider coverage |
| Email/FCM/TURN Internet/Android device | NOT RUN; không có external provider, relay internet hoặc thiết bị nghiệm thu |

Kết luận B: patch giải quyết blocker heartbeat và snapshot thử nghiệm tích hợp được các luồng đã chạy. N2 phải review/đưa patch vào branch chính thức và chạy lại trên merge candidate chuẩn; kết quả B không chứng minh external delivery/media.

## Ma trận các trạng thái cần phân biệt

- **Không có Git merge conflict:** đã xác nhận ở cả A/B.
- **Build:** `typecheck` và `build` thành công ở A/B; Docker build N1 độc lập thành công. Docker build của đúng snapshot B chưa chạy sau heartbeat assertion mới.
- **Runtime:** combined PostgreSQL/HTTP/Socket.IO test pass luồng chính; A có lỗi runtime nghiệp vụ sau >30 giây vì heartbeat.
- **Contract:** domain/messaging contract checker và schema test pass; còn review producer/consumer và full 16-operation N2 coverage.
- **Nghiệp vụ:** quyền, message/file/poll/receipt/call/revoke đã kiểm trong kịch bản nêu; không khái quát sang chức năng ngoài test.
- **CI/GitHub:** chưa chạy GitHub Actions thật; `origin/main` thiếu ownership rules tin cậy nên PR ownership bootstrap còn chặn.

## Hạn chế và bước xác nhận chính thức

Các worktree mô phỏng dùng source remote đã fetch và sửa tạm trong snapshot; không tạo merge commit. Nhóm trưởng cần review/tách các file `app/**`, `gradle/**`, `.idea/**` ngoài ownership trong diff N2; merge PR backend sau khi N2 cập nhật patch; chạy CI bắt buộc ở merge queue/main; nghiệm thu dịch vụ ngoài và thiết bị riêng. Không dùng PASS của snapshot để khẳng định các thành phần chưa chạy.
