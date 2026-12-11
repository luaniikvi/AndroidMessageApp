# Các yêu cầu phối hợp sau phát triển độc lập

> **Snapshot lịch sử (trước khi ghép N2).** Trạng thái IR-09/heartbeat bên dưới là đề xuất tại thời điểm đó; gateway runtime hiện có heartbeat. Xem [README gốc](../../README.md), [ARCHITECTURE](../ARCHITECTURE.md).

Các mục dưới đây ghi nhận điểm tích hợp cần nhóm xác nhận. Port và hành vi chia sẻ cần producer/consumer review trước khi bật tích hợp chính thức.

| ID | Trạng thái | Đã làm và phần cần nhóm review |
|---|---|---|
| IR-01 | Đã cập nhật N1; còn chờ nhóm xác nhận | Branch N1 chính thức là `feat/server-domain`; xác nhận mapping các branch còn lại và reviewer. |
| IR-02 | Chặn tích hợp/merge thật | Base main thiếu rules/trusted checker, checker fail OWNERSHIP_BOOTSTRAP_REQUIRED; CODEOWNERS thiếu username. Nhóm review bootstrap, cung cấp owner và bật required checks; N1 không bypass CI/protection. |
| IR-03 | Có facade tạm, chờ review N2 | DomainPort giữ getUserPublic/getActivityPolicy read-only như Mốc0. Không đổi chữ ký, chưa coi đã được phê duyệt. |
| IR-04 | Implementation N1 có; chờ N2 thật | Factory DI giữ createMessagingModule, ports typed. N1 services chạy với test adapters, production thiếuN2 báo503. N2 cung cấp implementation/đề nghị dependency qua N1. |
| IR-05 | Chờ implementation N2 | Giữ test:messaging/test:smoke/contracts:check/mock, thiếu file failBLOCKED. test:smoke:n1 riêng kiểm46 API không thay check nhóm. |
| IR-06 | Projection tạm, chờ schema N2 review | MessageProjection nguyên wire shape v1 dùng pollresponse. Khi N2 có schema chuẩn review ref/re-export tương thích; không sửa messaging contract/implementation. |
| IR-07 | Chờ N4 | Dùng local exclude, không sửa .gitignore/Android. N4 quyết định root Android KotlinDSL so với cây android/Groovy trong tài liệu. |
| IR-08 | Có cơ chế tạm, chờ N2 review | N1 writes advisoryexclusive(713101,2); AccessPort(tx) shared cùngkey + rowlocks, callusers sorted/groupconversation. N2 authorize cùngTx trước khóa message/summary; recheck session trongTx. Serialize N1 có giới hạn throughput, cần review lock order/tải thật. |
| IR-09 | Implementation lifecycle/policy có; heartbeat thật chưa ghép | Giữ CallSignalingPort, factory thêm signalingActivity? optional heartbeat(actorSession,callId). N2 đề xuất gọi <=10s/socket hợp lệ; không thêm publiccommand. Fake clock/signaling pass, gateway/relay/heartbeat thật BLOCKED. |
| IR-10 | Đã tách adapter, email thật chờ cấu hình | ResetDelivery qua RESET_DELIVERY_MODULE/createResetDelivery. Fake payload tests pass, token khôngHTTP/log; acceptedtrue dùemailmissing/deliveryfail. Cần link/deeplink và provider retry bềnvững, email thật NOT RUN. |
| IR-11 | Có quyết định nội bộ, chờ N2/N4 review | Snapshot orderedUUIDs ở domain.list_snapshots, TTL5phút, cursor AESGCM gắn actor/query; đọc lại quyền/hidden/privacy. Giữ API/DTO. Summary qua port, không unread riêng. Cần thống nhất TTL, snapshot consistency khi N2 có tin mới/giới hạn danh sách lớn. |
| IR-12 | Chờ merge thử nghiệm | N1 được kiểm tra trên branch riêng; merge thử nghiệm với N2 không thay thế review hợp đồng và required checks khi tích hợp chính thức. |

Không thêm physical delete conversation, CALL message hoặc unread mới. Không triển khai groupcall/recording/WebRTC/relay/upload/FCM thay owner. Các giả định nội bộ bổ sung:

- Chuyển OWNER hạ người cũ xuốngADMIN vì contract không chỉ rõ vai trò sau chuyển; giữ đúng mộtOWNER, test quyền có. Nhóm N4 review UI/cách diễn đạt.
- Block không tự xóa friendship/pending hoặc nhóm vì v1 chỉ cấm tương tác; unblock giữ dữ liệu cũ. Cần nhóm xác nhận mong muốn sản phẩm trước khi đổi hành vi.
- Request accept/reject khi call vừa timeout trả projection ENDED đã chốt để không rollback timeout, không hồi sinh call. Session thuaaccept409CALL_TAKEN, session sai điều khiển403CALL_NOT_PARTICIPANT.
- Cursor snapshot giữ thứ tự nhưng nội dung được refresh và loại bỏ tài nguyên mất quyền; không lưu projection riêng tư cũ.
- Event/delivery saucommit chưa có outbox; transportfailure log mã lỗi, không báo rollback thao tác đã commit. N2/client reconnect GET lại, deliveryprovider cần retry riêng.
