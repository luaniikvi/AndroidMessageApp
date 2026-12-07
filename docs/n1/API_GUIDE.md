# API N1 — contract và stub Mốc 0

Prefix `/api/v1`; camelCase, UUID, thời gian ISO UTC Z. Success `{data,requestId}`; null vẫn HTTP 200. Lỗi `{error:{code,message,fields},requestId}`. Page `{items,nextCursor}`, limit mặc định 30/max 100, q<=100; cursor opaque. Actor lấy từ Bearer session. Toàn bộ 46 endpoint mục 3/9 đã chuyển schema nhưng chưa có success nghiệp vụ thật.

Nguồn máy đọc: `contracts/domain/openapi.json`, `schema.json`, `routes.json`; common scalar/error ở `contracts/common/schema.json`. Mỗi operation có request/query/path, response DTO, status và auth metadata. Mỗi API đều có ví dụ đầy đủ trong `contracts/fixtures/domain/http.json` theo operationId: `request`, `contractSuccess`, `baselineError`, `authorizationError`. `contractSuccess` là mục tiêu v1; provider hiện chỉ chứng minh stub/auth/validation. Xem errors.json cho mã lỗi, scenarios.json cho user/member/poll/call/event.

## Gọi thử server hiện tại

```powershell
Invoke-RestMethod http://127.0.0.1:3101/health
Invoke-RestMethod http://127.0.0.1:3101/ready
# HTTP 503: request hợp lệ, chưa triển khai đăng ký.
$body = @{email='alice@example.invalid';password='LocalDemoOnly-ChangeMe';displayName='Alice'} | ConvertTo-Json
try { Invoke-RestMethod -Method Post -Uri http://127.0.0.1:3101/api/v1/auth/register -ContentType application/json -Body $body }
catch { [int]$_.Exception.Response.StatusCode; $_.ErrorDetails.Message }
# HTTP 401 AUTH_REQUIRED, chưa có public API cấp token ở Mốc 0.
try { Invoke-RestMethod http://127.0.0.1:3101/api/v1/me }
catch { [int]$_.Exception.Response.StatusCode; $_.ErrorDetails.Message }
```

Không lấy token fake để tắt auth server thật. Seed chỉ tạo dữ liệu demo. Domain test host tự tạo session test/issue JWT; server bình thường dùng PgSessionLookup kiểm tra DB.

## Request/response/error của bất kỳ API

Ví dụ từ root, đổi method/path để xem từng trường bắt buộc/nullable ở ví dụ tương ứng. JSON Schema là nguồn kiểm tra type/optional, fixture là ví dụ dữ liệu.

```powershell
$examples = Get-Content -Raw -Encoding UTF8 contracts/fixtures/domain/http.json | ConvertFrom-Json
$examples | Where-Object { $_.request.method -eq 'POST' -and $_.request.path -eq '/auth/login' } | ConvertTo-Json -Depth 30
# Tạo poll: chọn theo operationId.
$examples | Where-Object operationId -eq 'polls_post__conversations_id_polls' | ConvertTo-Json -Depth 30
# Xem hết endpoint và operationId để chọn ví dụ.
Get-Content -Raw contracts/domain/routes.json | ConvertFrom-Json | Select-Object method,path,operationId,response,status
```

Tại Mốc 0 public body sai trả 422, protected thiếu token trả 401; request hợp lệ và có auth trả 503 với fields null. Test provider trong `server/tests/domain/contracts.unit.test.ts` duyệt từng API cùng fixture. Chưa có provider test success cho nghiệp vụ tương lai.

## Các quy tắc phải giữ khi bật implementation

Auth: rotate refresh trong Tx; hash refresh/reset; reset một lần và request reset luôn accepted true; revoke socket/session khi logout. Email người khác không xuất hiện trong UserPublic. Avatar qua AttachmentPort N2, không upload API N1.

DIRECT unique cặp, mở lại hidden; list ghép summary/unread từ N2; cursor snapshot, preferences riêng actor; không xóa vật lý. Nhóm/current membership/OWNER/ADMIN theo contract; rời nhóm mất read/send/download. Group clientRequestId và poll clientMessageId có fingerprint/idempotency; poll + tin POLL chung Tx MessageCommands, khóa poll khi vote/close; event sau commit. Đây là yêu cầu Mốc 1–3, chưa là implementation hoàn thành.

Calls chỉ DIRECT, AUDIO/VIDEO; RINGING 45s → CONNECTING 30s → ACTIVE khi hai selected session connected → ENDED terminal. Signaling mất >30s thì kết thúc; mỗi user một call chưa ended. Session callee đầu tiên thắng. History giữ sau block; credential/control vẫn kiểm tra đúng session/quyền. Chưa có worker/lifecycle/ICE credential/media thật; CallSignalingPort stub từ chối 503. Không thêm type CALL hoặc unread.

## Danh mục endpoint

Tất cả endpoint dưới hiện STUB 503 sau auth/validation. Cột success là status/DTO contract tương lai, nằm trong success envelope. Request body và query chính xác nằm trong OpenAPI/fixture theo đường dẫn này.

| Method + path | Request schema | Success data/status | Public |
|---|---|---|---|
| POST `/auth/register` | `body: identity_post__auth_registerBody` | Session, 201 | true |
| POST `/auth/login` | `body: identity_post__auth_loginBody` | Session, 200 | true |
| POST `/auth/refresh` | `body: identity_post__auth_refreshBody` | Session, 200 | true |
| POST `/auth/logout` | `body: identity_post__auth_logoutBody` | Null, 200 | false |
| POST `/auth/password-reset/request` | `body: identity_post__auth_password_reset_requestBody` | Accepted, 200 | true |
| POST `/auth/password-reset/confirm` | `body: identity_post__auth_password_reset_confirmBody` | Null, 200 | true |
| GET `/me` | `none` | UserSelf, 200 | false |
| PATCH `/me` | `body: identity_patch__meBody` | UserSelf, 200 | false |
| PUT `/me/password` | `body: identity_put__me_passwordBody` | Null, 200 | false |
| PATCH `/me/privacy` | `body: identity_patch__me_privacyBody` | Privacy, 200 | false |
| GET `/users` | `query: social_get__usersQuery` | PageUserPublic, 200 | false |
| GET `/users/{userId}` | `params: social_get__users_userId_Params` | UserPublic, 200 | false |
| GET `/users/{userId}/activity` | `params: social_get__users_userId_activityParams` | Activity, 200 | false |
| POST `/friend-requests` | `body: social_post__friend_requestsBody` | FriendRequest, 201 | false |
| GET `/friend-requests` | `query: social_get__friend_requestsQuery` | PageFriendRequest, 200 | false |
| PUT `/friend-requests/{id}` | `body: social_put__friend_requests_id_Body, params: social_put__friend_requests_id_Params` | FriendRequest, 200 | false |
| GET `/friends` | `query: social_get__friendsQuery` | PageUserPublic, 200 | false |
| DELETE `/friends/{userId}` | `params: social_delete__friends_userId_Params` | Null, 200 | false |
| GET `/blocks` | `query: social_get__blocksQuery` | PageUserPublic, 200 | false |
| PUT `/blocks/{userId}` | `body: social_put__blocks_userId_Body, params: social_put__blocks_userId_Params` | Null, 200 | false |
| DELETE `/blocks/{userId}` | `params: social_delete__blocks_userId_Params` | Null, 200 | false |
| POST `/conversations/direct` | `body: conversations_post__conversations_directBody` | Conversation, 201 new / 200 retry | false |
| GET `/conversations` | `query: conversations_get__conversationsQuery` | PageConversation, 200 | false |
| GET `/conversations/{id}` | `params: conversations_get__conversations_id_Params` | Conversation, 200 | false |
| PATCH `/conversations/{id}/preferences` | `body: conversations_patch__conversations_id_preferencesBody, params: conversations_patch__conversations_id_preferencesParams` | ConversationPreferences, 200 | false |
| POST `/groups` | `body: groups_post__groupsBody` | Conversation, 201 | false |
| PATCH `/groups/{id}` | `body: groups_patch__groups_id_Body, params: groups_patch__groups_id_Params` | Conversation, 200 | false |
| GET `/groups/{id}/members` | `query: groups_get__groups_id_membersQuery, params: groups_get__groups_id_membersParams` | PageMember, 200 | false |
| POST `/groups/{id}/members` | `body: groups_post__groups_id_membersBody, params: groups_post__groups_id_membersParams` | Members, 200 | false |
| PATCH `/groups/{id}/members/{userId}` | `body: groups_patch__groups_id_members_userId_Body, params: groups_patch__groups_id_members_userId_Params` | Member, 200 | false |
| DELETE `/groups/{id}/members/{userId}` | `params: groups_delete__groups_id_members_userId_Params` | Null, 200 | false |
| PUT `/groups/{id}/owner` | `body: groups_put__groups_id_ownerBody, params: groups_put__groups_id_ownerParams` | Members, 200 | false |
| POST `/groups/{id}/leave` | `body: groups_post__groups_id_leaveBody, params: groups_post__groups_id_leaveParams` | Null, 200 | false |
| POST `/conversations/{id}/polls` | `body: polls_post__conversations_id_pollsBody, params: polls_post__conversations_id_pollsParams` | PollAnnouncement, 201 | false |
| GET `/polls/{pollId}` | `params: polls_get__polls_pollId_Params` | Poll, 200 | false |
| PUT `/polls/{pollId}/vote` | `body: polls_put__polls_pollId_voteBody, params: polls_put__polls_pollId_voteParams` | Poll, 200 | false |
| POST `/polls/{pollId}/close` | `body: polls_post__polls_pollId_closeBody, params: polls_post__polls_pollId_closeParams` | Poll, 200 | false |
| POST `/calls` | `body: calls_post__callsBody` | Call, 201 new / 200 retry | false |
| GET `/calls` | `query: calls_get__callsQuery` | PageCall, 200 | false |
| GET `/calls/{callId}` | `params: calls_get__calls_callId_Params` | Call, 200 | false |
| POST `/calls/{callId}/accept` | `body: calls_post__calls_callId_acceptBody, params: calls_post__calls_callId_acceptParams` | Call, 200 | false |
| POST `/calls/{callId}/cancel` | `body: calls_post__calls_callId_cancelBody, params: calls_post__calls_callId_cancelParams` | Call, 200 | false |
| POST `/calls/{callId}/connected` | `body: calls_post__calls_callId_connectedBody, params: calls_post__calls_callId_connectedParams` | Call, 200 | false |
| POST `/calls/{callId}/reject` | `body: calls_post__calls_callId_rejectBody, params: calls_post__calls_callId_rejectParams` | Call, 200 | false |
| POST `/calls/{callId}/end` | `body: calls_post__calls_callId_endBody, params: calls_post__calls_callId_endParams` | Call, 200 | false |
| GET `/calls/{callId}/ice-config` | `params: calls_get__calls_callId_ice_configParams` | IceConfig, 200 | false |
