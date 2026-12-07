# Ghi nhận an toàn và phối hợp tích hợp

Không sửa các file dưới đây vì thuộc N3/N5 hoặc foundation chung. Các nhận xét dựa trên source Android hiện có; repository không có backend để kiểm tra transaction, schema, auth hoặc gateway thực tế.

## Baseline cần chuyển N3

| Vị trí | Phát hiện | Đề nghị |
|---|---|---|
| data/entities/UserEntity.java; data/dao/UserDao.java; LoginActivity.java | Password được lưu và so sánh dạng rõ trong Room; đây là login local thử nghiệm, chưa phải authentication HTTP an toàn | N3 thay bằng SessionProvider/transport thật; không mang password local vào production; N1 lưu password hash phía server |
| AndroidManifest.xml: MainActivity exported=true | Activity có thể được ứng dụng khác mở và nhận userId qua Intent; baseline dựa vào userId thay vì session đáng tin cậy | N3 đánh giá exported=false và kiểm tra session ở entry, sau khi thống nhất navigation chung |
| data/AppDatabase.java | allowMainThreadQueries() gây I/O trên UI thread; database dùng chung chưa phân tách theo session | N3 chuyển repository/Room sang background và thiết kế cleanup/account isolation; không sửa schema trong N4 |
| AndroidManifest.xml + backup_rules/data_extraction_rules | Baseline allowBackup=true trong khi có dữ liệu account/password local | N3 rà soát backup, loại secret/account DB và dùng cơ chế token storage của nhóm |
| Foundation/bootstrap | Chưa có implementation session/HTTP/DI/notification dispatcher thật | Cung cấp auth single-flight refresh, cancellation, headers Retry-After và session revoke; restore graph trước deep link/push cold start |

## Baseline cần chuyển N5

| Vị trí | Phát hiện | Đề nghị |
|---|---|---|
| MessageActivity.loadMessages(); MessageRepository.getMessages() | Màn hình gọi getMessages() không lọc conversationId, có thể hiển thị tin của hội thoại khác trong database local | N5 dùng query theo conversation và kiểm tra session/access trước hiển thị; không sửa chat trong N4 |
| MessageAdapter / ConversationAdapter cũ | notifyDataSetChanged, data local và import trực tiếp MessageActivity không theo Navigator contract | N5 giữ quyền sở hữu chat; N3 chuyển home entry sang N4 sau khi inject; không trộn adapter cũ với API DTO mới |
| RealtimeClient implementation chưa có | Không xác minh được WSS, refresh auth, room lease/ref-count, reconnect, ACK/signaling cancellation | N5 phải implement các port đã duyệt và consumer/provider smoke tests; một socket/session, restore lease mà không nhân listener |

## Yêu cầu provider N1/N2 chưa thể kiểm chứng

- N1: unique DIRECT pair, group/poll/call idempotency và payload fingerprint; khóa membership/owner, 100 người, poll version/closed trong transaction.
- N1: actor từ token; không nhận actorId tùy ý; Call.canControl theo đúng session, accept đầu tiên thắng, busy lock và deadline worker compare-and-set.
- N1: revoked/block/removed phải kết thúc call, giải phóng busy lock và từ chối lịch sử/ICE không được phép; ENDED giữ nguyên reason/timestamps.
- N2: call.signal relay chỉ đúng peer session được chọn; chặn người thứ ba, negotiation cũ, SDP/candidate vượt cỡ, rate limit; không ghi SDP/credential vào logs/database/push.
- N2/N3: GROUP_AVATAR ownership/purpose/MIME thật/10 MiB stream limit và attachment access revocation; không chỉ kiểm tra extension.
- N2: conversation summary/unread và poll announcement transaction; event publish sau commit; push socket dùng cùng entity ID để dedup.
- N3/N5: callback subscribe trả lease có ref-count, close không ngắt room chat của feature khác; token/HTTP implementation không nằm trong N4.

## Điểm chưa rõ trong hợp đồng cần thống nhất

- Final QA phát hiện khoảng trống Mốc 0: callback lỗi dùng `ApiError` thay tên kiểu `TransportError`; event port dùng `JSONObject` đã validate thay union Java `V1Event` có kiểu. Wire schema vẫn theo V1 nhưng Java ports chưa đạt trọn yêu cầu typed contracts tại mục 7.1. N3/N5 cần thống nhất baseline kiểu Java và adapter trước nghiệm thu integration; N4 không tự đổi chữ ký public trong Final QA.
- Route class hiện chứa các route N4 và đích Chat; chưa có các route account/friends của N3 trong hợp đồng toàn app. N4 đã giới hạn registration vào đúng 8 route sở hữu, tránh chiếm route thành viên khác khi enum được mở rộng.

- Chưa chỉ định độ dài tối đa tên nhóm. N4 chỉ chặn tên trắng, không tự đặt giới hạn wire mới.
- Chữ ký Java trong tài liệu là rút gọn. Các interface mới trong foundation/contracts cần N3/N5 review trước merge; người dùng đã duyệt việc tạo baseline này trong phiên làm việc.
- Thiếu device/FCM/session bootstrap implementation nên không chứng minh được call notification mở đúng khi process chưa chạy. N4 không giả session hoặc tự tạo transport để bù.
- Thời gian hiển thị/expiry client dựa trên timestamp server và giờ thiết bị; khi kiểm thử cần cả thiết bị lệch giờ. Server vẫn là nguồn quyết định state/expiry.
- Chưa đánh giá Bluetooth routing; UI V1 có speaker/earpiece/wired/USB routing, không xin thêm BLUETOOTH_CONNECT ngoài đề xuất đã duyệt.

Không có kết luận rằng ứng dụng hoặc backend đã an toàn hoàn toàn. Cần provider test và kiểm thử tích hợp trên môi trường triển khai.
