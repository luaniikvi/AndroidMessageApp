# Hướng dẫn tích hợp N1

46 API N1 được kiểm thử độc lập. Port dùng chung cần producer/consumer review theo hợp đồng trước tích hợp chính thức. Không bypass CI/ownership. N1 không chứa implementation messaging/realtime/upload/push/FCM/receipts/summary/relay của N2.

## N2 — ghép tại composition root

Đọc server/src/foundation/{ports,dto,db,auth}.ts và bootstrap/factories.ts. Export createMessagingModule(dependencies):Promise<MessagingModule>, nhận db/auth/access/domain/callSignaling; trả {ports,register,close}. Truyền factory trực tiếp vào createApp khi test hoặc MESSAGING_FACTORY_MODULE=fileURL tuyệt đối trong deployment. Không nhận đường dẫn từ HTTP. N1 chỉ gọi interface, không import implementationN2.

ports gồm ChatSummaryPort/MessageCommands/AttachmentPort/PresencePort/EventPublisher. ChatSummary.getMany phải có summary mọiID (kể cả rỗng); N1 không unread riêng/không đọc bảngN2. Poll create gọi createPollAnnouncement đúng Tx cùng domain.polls/options, N2 đăng ký message.created/conversation.updated qua tx.afterCommit. Fail phải throw để cả poll/message rollback; retry cùng actor/clientMessageId trả cùngmessage, khác payload conflict. N1 không lưu FK messages ngược hoặc cacheMessage trên domain.

AccessPort.authorize READ/SEND/PIN/MANAGE có Tx optional; N2 mutation/file quyền cần cùng Tx. DIRECT block vẫn READ, SEND/PIN từ chối; GROUP current membership; PIN/MANAGE OWNER/ADMIN. N2 kiểm ownership file/message/recalled thêm. DomainPort đề xuất facade read-only getUserPublic/getActivityPolicy, giữ chữ ký cũ.

## Lock và revoke

N1 mutate giữ advisory exclusive(713101,2), AccessPort(tx) shared cùngkey rồi FOR SHARE conversation/membership. N2 nên authorize trước khóa message/summary để tránh đảo thứ tự. N1 group mutation khóa conversation và call locksuser theoID. Giải pháp serialize write N1 có hạn thông lượng; IR08 cần N2 review, chưa tự chốt toànnhóm.

Để chống session revoke race, gateway/messaging kiểm session trong cùng transaction bênN2; handshake/auth trước đó không đủ cho request đang chờlock. N1 tự recheck actor trong mutate. Logout/reset/password revoke session DB, kết thúc call cùngTx; saucommit publish session.revoked rồi revokeSession. Membership removal cập nhật left_at, publish membership.changed và revokeConversationAccess saucommit. Gateway/download phải recheck AccessPort cho mọi thao tác, không chỉ dựa room membership cũ.

Callbacks saucommit lỗi không rollback data; hiện chưa outbox/retry bềnvững, client GET lại khi reconnect. Event chỉ invalidate khi projection phụ thuộc actor (poll.myOptionId/call.canControl).

## Calls và heartbeat đề xuất IR09

Giữ CallSignalingPort.authorizeAndRoute(actorSession,signal) → peerSessionId/normalizedSignal. Không có receiverId từ client, không broadcast SDP/ICE. N2 schema/rate/transport có trách nhiệm riêng; N1 policy cũng kiểm schema, byteSDP/candidate, participant/selectedsession/state/negotiation/dedup/rate240/min/call. Signal ACK/relay không khẳng định media.

Factory thêm signalingActivity? optional: heartbeat(actorSession,callId). N2 chỉ gọi cho session đã auth và socket signaling còn sống, đề xuất mỗi<=10s; heartbeat không tăngversion. Chưa review/tích hợp gateway thật, nên N1 ACTIVE tự kết thúc DISCONNECTED khi quá30s khôngheartbeat. Không âm thầm thêm HTTP/socket command vào v1. Gateway reconnect phải GETCall, ENDED thì đóngmedia. N1 worker startup +1s xử lý timeout/revoked/block/lock tồnđọng. OFFER/ANSWER/ICE không lưu payload; hashdedup/negotiation metadata xóa khiend.

ICE endpoint cấp HMAC credential khi TURN configured, auth/session/SEND cònquyền. TURN infra chỉ mẫu choVPS, chưa nghiệmthu forcedrelay/twodevices. N2 push calls chỉ IDs/version, không SDP/ICE/credential.

## Email delivery

RESET_DELIVERY_MODULE có createResetDelivery():Promise<ResetDelivery>; send({email,token,expiresAt}). Link/deeplink/SMTP/provider do adapter cấuhình, không publictoken trong API/log. Test delivery ghi nhận payload trongRAM. Reset request acceptedtrue cảmissingemail/deliveryfailure; reporter ghi mã AFTER_COMMIT_FAILED khôngsecret. Chưa xácminh email thật; retry bềnvững thuộc adapter/provider vận hành.

## Android N3/N4/N5

OpenAPI: contracts/domain/openapi.json; schema/fixture v1 cùngthưmục; Postman collection. baseURL dev :3101/api/v1, emulator dùng hostbridge phùhợp. UserPublic khôngemail, Nullable/optional đúngschema, Page.nextCursoropaque, lỗi xửlý error.code. Token refreshrotate: client chỉ một refreshđangchạy; token cũ không dùnglại. call.canControl projection/session, không broadcastDTO chung.

N3 auth/profile/social/privacy; N4 conversations/groups/polls/calls; N5 chat chỉ quaN2 và routecalls củaN4. Bubble/realtime/FCM/mediaUI không triểnkhaiN1. SourceAndroidrootgiữnguyên. N1độc lập không cónghĩa chat/hai thiếtbị đãtíchhợp.

## Checks và Git

N1 chạy `lint`, `typecheck`, `build`, `test:domain`, `test:integration`, `test:migrations` và `test:smoke:n1` độc lập. Kiểm tra messaging/contracts chạy trên merge-group có đủ N1 và N2; N2 vẫn sở hữu implementation messaging/contracts. N1 chỉ cập nhật ownership branch sang `feat/server-domain`; không đổi contract dùng chung khi chưa review.
