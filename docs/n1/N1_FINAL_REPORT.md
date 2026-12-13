# Báo cáo bàn giao N1

## Phạm vi và kết quả

Đối chiếu theo ba tài liệu gốc: N1 sở hữu domain identity/social/conversations/groups/polls/calls, bootstrap/foundation, migration runner và migration `D_*`, CI server, cấu hình server, TURN mẫu và test domain. N2 sở hữu messaging/files/reactions/pins/receipts/summary, realtime/presence, push, migration `M_*`, contracts/mock messaging. Không có thay đổi Android hoặc implementation N2 được đưa vào branch N1.

Candidate `feat/server-domain` được tạo từ `origin/feat/server-domain` trong worktree riêng `C:\Users\SUGARLAP\Desktop\chatApp-n1-final`. Bản sửa nguồn N1 hợp lệ lấy có chọn lọc từ worktree N1 ban đầu; các file cá nhân, `docs/n1/input`, `.idea`, Android, build output và env không được chép vào.

N1 có 46 API với handler domain thật, PostgreSQL repository/service, authorization, migration, contract/schema/fixtures và test host có adapter giả cho N2. Các bổ sung sau thử tích hợp là: sửa error mapping chung để giữ mã HTTP lỗi của N2, tăng an toàn giải phóng kết nối migration nếu unlock lỗi, cho test host tạo DB tạm có tên kiểm soát khi chạy trong compose tích hợp, bổ sung test service guard và sửa regression INVALID_CURSOR. Bootstrap tích hợp N1 nằm trong các file N1 sở hữu và nạp host N2 muộn; nó không chứa implementation messaging.

## Kiểm thử N1 độc lập

Trên candidate N1 với Node 24.17.0 và PostgreSQL 17.7 tạm, đã chạy `npm ci`, `lint`, `typecheck`, `build`, domain tests, PostgreSQL integration, migrations, `test:smoke:n1`; Docker build cũng thành công. Kết quả: 63 domain tests, 6 integration scenarios, 3 migration scenarios, đủ 46/46 API N1 có provider success trên PostgreSQL. API smoke độc lập dùng fake ports N2, đúng thiết kế và không được tính là tích hợp N2 thật.

Chênh lệch báo cáo 58/63: 58 là số trên snapshot chưa có `server/tests/domain/services.unit.test.ts`; file test N1 đã có trong thay đổi chưa commit của workspace gốc thêm 5 service-guard cases. Candidate có 63 pass, không mất test.

## Kết quả tích hợp

`MERGE_VALIDATION_REPORT.md` phân biệt Git merge, build, runtime, contract và nghiệp vụ. N1 + N2 merge tự động không có Git conflict. Trên snapshot B, lint/typecheck/build, N1 63 unit + 6 PostgreSQL scenarios + 3 migration + smoke 46/46, N2 typecheck/contracts/6 test scenarios ở PGlite và PostgreSQL mode đều pass; shared HTTP/PostgreSQL/Socket.IO smoke pass với heartbeat regression 31 giây. N2 standalone remote cũng pass typecheck, contract check và 6 test scenarios ở cả hai modes.

Remote N2 nguyên trạng vẫn có blocker có thể tái hiện: gateway không gửi signaling heartbeat vào `CallSignalingPort`; call ACTIVE kết thúc DISCONNECTED sau hơn 30 giây dù socket signaling còn sống. Regression 31 giây fail với raw `origin/feat/server-messaging`, pass khi thêm heartbeat 10 giây ở kịch bản B. Vì vậy khả năng tích hợp đã được kiểm chứng có điều kiện, không tuyên bố remote N2 hiện tại tương thích hoàn toàn.

## Blocker và giới hạn nghiệm thu

- N2 cần áp dụng và review patch trong `N2_REQUIRED_CHANGES.md`, nhất là heartbeat signaling. Chưa sửa/push `feat/server-messaging`.
- `origin/main` hiện chưa có ownership rules tin cậy theo log/repo hiện có; PR ownership checker sẽ yêu cầu nhóm bootstrap/review rules. `.github/CODEOWNERS` chưa có username được nhóm xác nhận. Không bypass hai gate này.
- CI độc lập N1 được cấu hình theo `feat/server-domain`; gate N1+N2 trên merge candidate chạy khi N2 đã hiện diện. CI GitHub thật chưa chạy vì không push.
- Không nghiệm thu Email SMTP/reset delivery thật, FCM delivery thật, media/WebRTC hai thiết bị, TURN Internet/ép relay, Android device flow. Push/file/call signaling backend dùng test adapters/dịch vụ giả hoặc local PostgreSQL trong bài test.
- Bộ test tích hợp thực hiện các luồng trọng yếu nhưng chưa phải bảng smoke xác nhận riêng toàn bộ 16 API N2 hoặc nghiệm thu mọi nhánh nghiệp vụ production.

## Việc nhóm trưởng cần làm

Review ownership/contract và patch N2; yêu cầu N2 cập nhật branch của mình; merge theo PR/merge queue trên base mới nhất; xác nhận required checks/ownership rules; chạy lại migration clean/upgrade và các job N1/N2/shared integration trên đúng merge candidate. Chỉ bật tính năng production khi external adapter được cấu hình và các kiểm thử tương ứng pass.

Không có commit, push, force push hoặc thay đổi `main` trong lượt này. Xem `N1_CHANGE_SUMMARY.md` để biết chính xác candidate files và lệnh git add thủ công.
