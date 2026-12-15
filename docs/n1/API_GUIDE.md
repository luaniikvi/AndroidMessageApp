# API N1 v1 — phương án B

46 API đã có implementation N1 và success provider test PostgreSQL; fake adapter chỉ dùng cho N1 độc lập. Bộ tích hợp N1+N2 chạy được ở snapshot thử nghiệm; remote N2 cần sửa heartbeat trước khi gọi tương thích hoàn chỉnh. Xem `N1_INTEGRATION_COMPATIBILITY.md` và `MERGE_VALIDATION_REPORT.md`. Prefix `/api/v1`; JSON camelCase/UUID/UTC; Bearer access token; actor không lấy từ body. Success `{data,requestId}`, null vẫn 200; lỗi `{error:{code,message,fields},requestId}`. Page `{items,nextCursor}`, limit 30/max 100, q <= 100. Cursor opaque, sống 5 phút và gắn actor/query.

OpenAPI/schema: contracts/domain/openapi.json, schema.json và contracts/common/schema.json. Ví dụ máy đọc: contracts/fixtures/domain/http.json; lỗi/errors và scenarios bên cạnh. Postman: contracts/domain/postman.json; đặt biến rỗng bằng dữ liệu local, không lưu secret vào Git. Các token/password ví dụ dưới là placeholder, không credential thật.

Flow: module/index.ts handler → service.ts → repository/SQL hoặc port → PostgreSQL → DTO/envelope; foundation validation/auth trước handler. Test success kiểm bằng npm run test:smoke:n1, yêu cầu46/46operations. Unit chung validate schema/auth; business/security/concurrency trong *.integration.test.ts, không coi schema-only test là unit từng nhánh nghiệp vụ.

| Method | Endpoint | Module | Implementation | Dependency |
|---|---|---|---|---|
| POST | `/api/v1/auth/register` | identity | `server/src/domain/identity/index.ts` | Không trực tiếp (UserPublic qua AccessPort N1) |
| POST | `/api/v1/auth/login` | identity | `server/src/domain/identity/index.ts` | Không trực tiếp (UserPublic qua AccessPort N1) |
| POST | `/api/v1/auth/refresh` | identity | `server/src/domain/identity/index.ts` | Không trực tiếp (UserPublic qua AccessPort N1) |
| POST | `/api/v1/auth/logout` | identity | `server/src/domain/identity/index.ts` | EventPublisher khi revoke |
| POST | `/api/v1/auth/password-reset/request` | identity | `server/src/domain/identity/index.ts` | ResetDelivery |
| POST | `/api/v1/auth/password-reset/confirm` | identity | `server/src/domain/identity/index.ts` | EventPublisher khi revoke |
| GET | `/api/v1/me` | identity | `server/src/domain/identity/index.ts` | Không trực tiếp (UserPublic qua AccessPort N1) |
| PATCH | `/api/v1/me` | identity | `server/src/domain/identity/index.ts` | AttachmentPort nếu gán ảnh |
| PUT | `/api/v1/me/password` | identity | `server/src/domain/identity/index.ts` | EventPublisher khi revoke |
| PATCH | `/api/v1/me/privacy` | identity | `server/src/domain/identity/index.ts` | Không trực tiếp (UserPublic qua AccessPort N1) |
| GET | `/api/v1/users` | social | `server/src/domain/social/index.ts` | Không trực tiếp (UserPublic qua AccessPort N1) |
| GET | `/api/v1/users/{userId}` | social | `server/src/domain/social/index.ts` | Không trực tiếp (UserPublic qua AccessPort N1) |
| GET | `/api/v1/users/{userId}/activity` | social | `server/src/domain/social/index.ts` | PresencePort (khi policy cho phép) |
| POST | `/api/v1/friend-requests` | social | `server/src/domain/social/index.ts` | Không trực tiếp (UserPublic qua AccessPort N1) |
| GET | `/api/v1/friend-requests` | social | `server/src/domain/social/index.ts` | Không trực tiếp (UserPublic qua AccessPort N1) |
| PUT | `/api/v1/friend-requests/{id}` | social | `server/src/domain/social/index.ts` | Không trực tiếp (UserPublic qua AccessPort N1) |
| GET | `/api/v1/friends` | social | `server/src/domain/social/index.ts` | Không trực tiếp (UserPublic qua AccessPort N1) |
| DELETE | `/api/v1/friends/{userId}` | social | `server/src/domain/social/index.ts` | Không trực tiếp (UserPublic qua AccessPort N1) |
| GET | `/api/v1/blocks` | social | `server/src/domain/social/index.ts` | Không trực tiếp (UserPublic qua AccessPort N1) |
| PUT | `/api/v1/blocks/{userId}` | social | `server/src/domain/social/index.ts` | Không trực tiếp (UserPublic qua AccessPort N1) |
| DELETE | `/api/v1/blocks/{userId}` | social | `server/src/domain/social/index.ts` | Không trực tiếp (UserPublic qua AccessPort N1) |
| POST | `/api/v1/conversations/direct` | conversations | `server/src/domain/conversations/index.ts` | ChatSummaryPort/EventPublisher |
| GET | `/api/v1/conversations` | conversations | `server/src/domain/conversations/index.ts` | ChatSummaryPort/EventPublisher |
| GET | `/api/v1/conversations/{id}` | conversations | `server/src/domain/conversations/index.ts` | ChatSummaryPort/EventPublisher |
| PATCH | `/api/v1/conversations/{id}/preferences` | conversations | `server/src/domain/conversations/index.ts` | ChatSummaryPort/EventPublisher |
| POST | `/api/v1/groups` | groups | `server/src/domain/groups/index.ts` | ChatSummaryPort/AttachmentPort/EventPublisher |
| PATCH | `/api/v1/groups/{id}` | groups | `server/src/domain/groups/index.ts` | ChatSummaryPort/AttachmentPort/EventPublisher |
| GET | `/api/v1/groups/{id}/members` | groups | `server/src/domain/groups/index.ts` | ChatSummaryPort/AttachmentPort/EventPublisher |
| POST | `/api/v1/groups/{id}/members` | groups | `server/src/domain/groups/index.ts` | ChatSummaryPort/AttachmentPort/EventPublisher |
| PATCH | `/api/v1/groups/{id}/members/{userId}` | groups | `server/src/domain/groups/index.ts` | ChatSummaryPort/AttachmentPort/EventPublisher |
| DELETE | `/api/v1/groups/{id}/members/{userId}` | groups | `server/src/domain/groups/index.ts` | ChatSummaryPort/AttachmentPort/EventPublisher |
| PUT | `/api/v1/groups/{id}/owner` | groups | `server/src/domain/groups/index.ts` | ChatSummaryPort/AttachmentPort/EventPublisher |
| POST | `/api/v1/groups/{id}/leave` | groups | `server/src/domain/groups/index.ts` | ChatSummaryPort/AttachmentPort/EventPublisher |
| POST | `/api/v1/conversations/{id}/polls` | polls | `server/src/domain/polls/index.ts` | MessageCommands/EventPublisher |
| GET | `/api/v1/polls/{pollId}` | polls | `server/src/domain/polls/index.ts` | MessageCommands/EventPublisher |
| PUT | `/api/v1/polls/{pollId}/vote` | polls | `server/src/domain/polls/index.ts` | MessageCommands/EventPublisher |
| POST | `/api/v1/polls/{pollId}/close` | polls | `server/src/domain/polls/index.ts` | MessageCommands/EventPublisher |
| POST | `/api/v1/calls` | calls | `server/src/domain/calls/index.ts` | EventPublisher; TURN config; heartbeat N2 |
| GET | `/api/v1/calls` | calls | `server/src/domain/calls/index.ts` | EventPublisher; TURN config; heartbeat N2 |
| GET | `/api/v1/calls/{callId}` | calls | `server/src/domain/calls/index.ts` | EventPublisher; TURN config; heartbeat N2 |
| POST | `/api/v1/calls/{callId}/accept` | calls | `server/src/domain/calls/index.ts` | EventPublisher; TURN config; heartbeat N2 |
| POST | `/api/v1/calls/{callId}/cancel` | calls | `server/src/domain/calls/index.ts` | EventPublisher; TURN config; heartbeat N2 |
| POST | `/api/v1/calls/{callId}/connected` | calls | `server/src/domain/calls/index.ts` | EventPublisher; TURN config; heartbeat N2 |
| POST | `/api/v1/calls/{callId}/reject` | calls | `server/src/domain/calls/index.ts` | EventPublisher; TURN config; heartbeat N2 |
| POST | `/api/v1/calls/{callId}/end` | calls | `server/src/domain/calls/index.ts` | EventPublisher; TURN config; heartbeat N2 |
| GET | `/api/v1/calls/{callId}/ice-config` | calls | `server/src/domain/calls/index.ts` | EventPublisher; TURN config; heartbeat N2 |

## POST /api/v1/auth/register

Mục đích: Tài khoản/phiên/hồ sơ/quyền riêng tư, thao tác /auth/register. Auth: public, refresh/reset vẫn cần token tương ứng. Success 201.

File: `server/src/domain/identity/index.ts` → `server/src/domain/identity/service.ts` → `server/src/domain/identity/repository.ts` hoặc port. Dependency: Không trực tiếp (UserPublic qua AccessPort N1). Test: `server/tests/domain/identity.integration.test.ts`, thêm security/call-races theo chức năng; chạy npm run test:smoke:n1 hoặc gọi Postman request cùng method/path trên demo có auth.

Request ví dụ (pathID thay bằng dữ liệu thật):

```json
{
  "method": "POST",
  "path": "/auth/register",
  "body": {
    "email": "alice@example.invalid",
    "password": "DemoOnly-ChangeMe",
    "displayName": "example"
  }
}
```

Response ví dụ contract (success thực tế dùng UUID/time/token server cấp):

```json
{
  "status": 201,
  "body": {
    "data": {
      "user": {
        "id": "11111111-1111-4111-8111-111111111111",
        "displayName": "example",
        "avatarAttachmentId": null,
        "bio": null,
        "email": "alice@example.invalid",
        "privacy": {
          "profileVisibility": "EVERYONE",
          "activityVisible": false
        },
        "createdAt": "2026-12-07T08:30:00Z"
      },
      "accessToken": "example",
      "accessExpiresAt": "2026-12-07T08:30:00Z",
      "refreshToken": "example",
      "refreshExpiresAt": "2026-12-07T08:30:00Z"
    },
    "requestId": "req-demo-001"
  }
}
```

Lỗi có thể gặp: AUTH_REQUIRED, SESSION_REVOKED, ALREADY_EXISTS, VALIDATION_ERROR, TOKEN_EXPIRED/AUTH_REQUIRED cho protected, INVALID_CURSOR khi querycursor sai, RATE_LIMITED, SERVICE_UNAVAILABLE khi dependency thiếu/lỗi. Ví dụ error:

```json
{
  "error": {
    "code": "AUTH_REQUIRED",
    "message": "Ví dụ lỗi; client xử lý code",
    "fields": null
  },
  "requestId": "req-example"
}
```

## POST /api/v1/auth/login

Mục đích: Tài khoản/phiên/hồ sơ/quyền riêng tư, thao tác /auth/login. Auth: public, refresh/reset vẫn cần token tương ứng. Success 200.

File: `server/src/domain/identity/index.ts` → `server/src/domain/identity/service.ts` → `server/src/domain/identity/repository.ts` hoặc port. Dependency: Không trực tiếp (UserPublic qua AccessPort N1). Test: `server/tests/domain/identity.integration.test.ts`, thêm security/call-races theo chức năng; chạy npm run test:smoke:n1 hoặc gọi Postman request cùng method/path trên demo có auth.

Request ví dụ (pathID thay bằng dữ liệu thật):

```json
{
  "method": "POST",
  "path": "/auth/login",
  "body": {
    "email": "alice@example.invalid",
    "password": "DemoOnly-ChangeMe"
  }
}
```

Response ví dụ contract (success thực tế dùng UUID/time/token server cấp):

```json
{
  "status": 200,
  "body": {
    "data": {
      "user": {
        "id": "11111111-1111-4111-8111-111111111111",
        "displayName": "example",
        "avatarAttachmentId": null,
        "bio": null,
        "email": "alice@example.invalid",
        "privacy": {
          "profileVisibility": "EVERYONE",
          "activityVisible": false
        },
        "createdAt": "2026-12-07T08:30:00Z"
      },
      "accessToken": "example",
      "accessExpiresAt": "2026-12-07T08:30:00Z",
      "refreshToken": "example",
      "refreshExpiresAt": "2026-12-07T08:30:00Z"
    },
    "requestId": "req-demo-001"
  }
}
```

Lỗi có thể gặp: AUTH_REQUIRED, SESSION_REVOKED, ALREADY_EXISTS, VALIDATION_ERROR, TOKEN_EXPIRED/AUTH_REQUIRED cho protected, INVALID_CURSOR khi querycursor sai, RATE_LIMITED, SERVICE_UNAVAILABLE khi dependency thiếu/lỗi. Ví dụ error:

```json
{
  "error": {
    "code": "AUTH_REQUIRED",
    "message": "Ví dụ lỗi; client xử lý code",
    "fields": null
  },
  "requestId": "req-example"
}
```

## POST /api/v1/auth/refresh

Mục đích: Tài khoản/phiên/hồ sơ/quyền riêng tư, thao tác /auth/refresh. Auth: public, refresh/reset vẫn cần token tương ứng. Success 200.

File: `server/src/domain/identity/index.ts` → `server/src/domain/identity/service.ts` → `server/src/domain/identity/repository.ts` hoặc port. Dependency: Không trực tiếp (UserPublic qua AccessPort N1). Test: `server/tests/domain/identity.integration.test.ts`, thêm security/call-races theo chức năng; chạy npm run test:smoke:n1 hoặc gọi Postman request cùng method/path trên demo có auth.

Request ví dụ (pathID thay bằng dữ liệu thật):

```json
{
  "method": "POST",
  "path": "/auth/refresh",
  "body": {
    "refreshToken": "example"
  }
}
```

Response ví dụ contract (success thực tế dùng UUID/time/token server cấp):

```json
{
  "status": 200,
  "body": {
    "data": {
      "user": {
        "id": "11111111-1111-4111-8111-111111111111",
        "displayName": "example",
        "avatarAttachmentId": null,
        "bio": null,
        "email": "alice@example.invalid",
        "privacy": {
          "profileVisibility": "EVERYONE",
          "activityVisible": false
        },
        "createdAt": "2026-12-07T08:30:00Z"
      },
      "accessToken": "example",
      "accessExpiresAt": "2026-12-07T08:30:00Z",
      "refreshToken": "example",
      "refreshExpiresAt": "2026-12-07T08:30:00Z"
    },
    "requestId": "req-demo-001"
  }
}
```

Lỗi có thể gặp: AUTH_REQUIRED, SESSION_REVOKED, ALREADY_EXISTS, VALIDATION_ERROR, TOKEN_EXPIRED/AUTH_REQUIRED cho protected, INVALID_CURSOR khi querycursor sai, RATE_LIMITED, SERVICE_UNAVAILABLE khi dependency thiếu/lỗi. Ví dụ error:

```json
{
  "error": {
    "code": "AUTH_REQUIRED",
    "message": "Ví dụ lỗi; client xử lý code",
    "fields": null
  },
  "requestId": "req-example"
}
```

## POST /api/v1/auth/logout

Mục đích: Tài khoản/phiên/hồ sơ/quyền riêng tư, thao tác /auth/logout. Auth: Bearer session hợp lệ. Success 200.

File: `server/src/domain/identity/index.ts` → `server/src/domain/identity/service.ts` → `server/src/domain/identity/repository.ts` hoặc port. Dependency: EventPublisher khi revoke. Test: `server/tests/domain/identity.integration.test.ts`, thêm security/call-races theo chức năng; chạy npm run test:smoke:n1 hoặc gọi Postman request cùng method/path trên demo có auth.

Request ví dụ (pathID thay bằng dữ liệu thật):

```json
{
  "method": "POST",
  "path": "/auth/logout",
  "body": {}
}
```

Response ví dụ contract (success thực tế dùng UUID/time/token server cấp):

```json
{
  "status": 200,
  "body": {
    "data": null,
    "requestId": "req-demo-001"
  }
}
```

Lỗi có thể gặp: AUTH_REQUIRED, SESSION_REVOKED, ALREADY_EXISTS, VALIDATION_ERROR, TOKEN_EXPIRED/AUTH_REQUIRED cho protected, INVALID_CURSOR khi querycursor sai, RATE_LIMITED, SERVICE_UNAVAILABLE khi dependency thiếu/lỗi. Ví dụ error:

```json
{
  "error": {
    "code": "AUTH_REQUIRED",
    "message": "Ví dụ lỗi; client xử lý code",
    "fields": null
  },
  "requestId": "req-example"
}
```

## POST /api/v1/auth/password-reset/request

Mục đích: Tài khoản/phiên/hồ sơ/quyền riêng tư, thao tác /auth/password-reset/request. Auth: public, refresh/reset vẫn cần token tương ứng. Success 200.

File: `server/src/domain/identity/index.ts` → `server/src/domain/identity/service.ts` → `server/src/domain/identity/repository.ts` hoặc port. Dependency: ResetDelivery. Test: `server/tests/domain/identity.integration.test.ts`, thêm security/call-races theo chức năng; chạy npm run test:smoke:n1 hoặc gọi Postman request cùng method/path trên demo có auth.

Request ví dụ (pathID thay bằng dữ liệu thật):

```json
{
  "method": "POST",
  "path": "/auth/password-reset/request",
  "body": {
    "email": "alice@example.invalid"
  }
}
```

Response ví dụ contract (success thực tế dùng UUID/time/token server cấp):

```json
{
  "status": 200,
  "body": {
    "data": {
      "accepted": true
    },
    "requestId": "req-demo-001"
  }
}
```

Lỗi có thể gặp: AUTH_REQUIRED, SESSION_REVOKED, ALREADY_EXISTS, VALIDATION_ERROR, TOKEN_EXPIRED/AUTH_REQUIRED cho protected, INVALID_CURSOR khi querycursor sai, RATE_LIMITED, SERVICE_UNAVAILABLE khi dependency thiếu/lỗi. Ví dụ error:

```json
{
  "error": {
    "code": "AUTH_REQUIRED",
    "message": "Ví dụ lỗi; client xử lý code",
    "fields": null
  },
  "requestId": "req-example"
}
```

## POST /api/v1/auth/password-reset/confirm

Mục đích: Tài khoản/phiên/hồ sơ/quyền riêng tư, thao tác /auth/password-reset/confirm. Auth: public, refresh/reset vẫn cần token tương ứng. Success 200.

File: `server/src/domain/identity/index.ts` → `server/src/domain/identity/service.ts` → `server/src/domain/identity/repository.ts` hoặc port. Dependency: EventPublisher khi revoke. Test: `server/tests/domain/identity.integration.test.ts`, thêm security/call-races theo chức năng; chạy npm run test:smoke:n1 hoặc gọi Postman request cùng method/path trên demo có auth.

Request ví dụ (pathID thay bằng dữ liệu thật):

```json
{
  "method": "POST",
  "path": "/auth/password-reset/confirm",
  "body": {
    "token": "example",
    "newPassword": "DemoOnly-ChangeMe"
  }
}
```

Response ví dụ contract (success thực tế dùng UUID/time/token server cấp):

```json
{
  "status": 200,
  "body": {
    "data": null,
    "requestId": "req-demo-001"
  }
}
```

Lỗi có thể gặp: AUTH_REQUIRED, SESSION_REVOKED, ALREADY_EXISTS, VALIDATION_ERROR, TOKEN_EXPIRED/AUTH_REQUIRED cho protected, INVALID_CURSOR khi querycursor sai, RATE_LIMITED, SERVICE_UNAVAILABLE khi dependency thiếu/lỗi. Ví dụ error:

```json
{
  "error": {
    "code": "AUTH_REQUIRED",
    "message": "Ví dụ lỗi; client xử lý code",
    "fields": null
  },
  "requestId": "req-example"
}
```

## GET /api/v1/me

Mục đích: Tài khoản/phiên/hồ sơ/quyền riêng tư, thao tác /me. Auth: Bearer session hợp lệ. Success 200.

File: `server/src/domain/identity/index.ts` → `server/src/domain/identity/service.ts` → `server/src/domain/identity/repository.ts` hoặc port. Dependency: Không trực tiếp (UserPublic qua AccessPort N1). Test: `server/tests/domain/identity.integration.test.ts`, thêm security/call-races theo chức năng; chạy npm run test:smoke:n1 hoặc gọi Postman request cùng method/path trên demo có auth.

Request ví dụ (pathID thay bằng dữ liệu thật):

```json
{
  "method": "GET",
  "path": "/me"
}
```

Response ví dụ contract (success thực tế dùng UUID/time/token server cấp):

```json
{
  "status": 200,
  "body": {
    "data": {
      "id": "11111111-1111-4111-8111-111111111111",
      "displayName": "example",
      "avatarAttachmentId": null,
      "bio": null,
      "email": "alice@example.invalid",
      "privacy": {
        "profileVisibility": "EVERYONE",
        "activityVisible": false
      },
      "createdAt": "2026-12-07T08:30:00Z"
    },
    "requestId": "req-demo-001"
  }
}
```

Lỗi có thể gặp: AUTH_REQUIRED, SESSION_REVOKED, ALREADY_EXISTS, VALIDATION_ERROR, TOKEN_EXPIRED/AUTH_REQUIRED cho protected, INVALID_CURSOR khi querycursor sai, RATE_LIMITED, SERVICE_UNAVAILABLE khi dependency thiếu/lỗi. Ví dụ error:

```json
{
  "error": {
    "code": "AUTH_REQUIRED",
    "message": "Ví dụ lỗi; client xử lý code",
    "fields": null
  },
  "requestId": "req-example"
}
```

## PATCH /api/v1/me

Mục đích: Tài khoản/phiên/hồ sơ/quyền riêng tư, thao tác /me. Auth: Bearer session hợp lệ. Success 200.

File: `server/src/domain/identity/index.ts` → `server/src/domain/identity/service.ts` → `server/src/domain/identity/repository.ts` hoặc port. Dependency: AttachmentPort nếu gán ảnh. Test: `server/tests/domain/identity.integration.test.ts`, thêm security/call-races theo chức năng; chạy npm run test:smoke:n1 hoặc gọi Postman request cùng method/path trên demo có auth.

Request ví dụ (pathID thay bằng dữ liệu thật):

```json
{
  "method": "PATCH",
  "path": "/me",
  "body": {
    "displayName": "example"
  }
}
```

Response ví dụ contract (success thực tế dùng UUID/time/token server cấp):

```json
{
  "status": 200,
  "body": {
    "data": {
      "id": "11111111-1111-4111-8111-111111111111",
      "displayName": "example",
      "avatarAttachmentId": null,
      "bio": null,
      "email": "alice@example.invalid",
      "privacy": {
        "profileVisibility": "EVERYONE",
        "activityVisible": false
      },
      "createdAt": "2026-12-07T08:30:00Z"
    },
    "requestId": "req-demo-001"
  }
}
```

Lỗi có thể gặp: AUTH_REQUIRED, SESSION_REVOKED, ALREADY_EXISTS, VALIDATION_ERROR, TOKEN_EXPIRED/AUTH_REQUIRED cho protected, INVALID_CURSOR khi querycursor sai, RATE_LIMITED, SERVICE_UNAVAILABLE khi dependency thiếu/lỗi. Ví dụ error:

```json
{
  "error": {
    "code": "AUTH_REQUIRED",
    "message": "Ví dụ lỗi; client xử lý code",
    "fields": null
  },
  "requestId": "req-example"
}
```

## PUT /api/v1/me/password

Mục đích: Tài khoản/phiên/hồ sơ/quyền riêng tư, thao tác /me/password. Auth: Bearer session hợp lệ. Success 200.

File: `server/src/domain/identity/index.ts` → `server/src/domain/identity/service.ts` → `server/src/domain/identity/repository.ts` hoặc port. Dependency: EventPublisher khi revoke. Test: `server/tests/domain/identity.integration.test.ts`, thêm security/call-races theo chức năng; chạy npm run test:smoke:n1 hoặc gọi Postman request cùng method/path trên demo có auth.

Request ví dụ (pathID thay bằng dữ liệu thật):

```json
{
  "method": "PUT",
  "path": "/me/password",
  "body": {
    "currentPassword": "DemoOnly-ChangeMe",
    "newPassword": "DemoOnly-ChangeMe"
  }
}
```

Response ví dụ contract (success thực tế dùng UUID/time/token server cấp):

```json
{
  "status": 200,
  "body": {
    "data": null,
    "requestId": "req-demo-001"
  }
}
```

Lỗi có thể gặp: AUTH_REQUIRED, SESSION_REVOKED, ALREADY_EXISTS, VALIDATION_ERROR, TOKEN_EXPIRED/AUTH_REQUIRED cho protected, INVALID_CURSOR khi querycursor sai, RATE_LIMITED, SERVICE_UNAVAILABLE khi dependency thiếu/lỗi. Ví dụ error:

```json
{
  "error": {
    "code": "AUTH_REQUIRED",
    "message": "Ví dụ lỗi; client xử lý code",
    "fields": null
  },
  "requestId": "req-example"
}
```

## PATCH /api/v1/me/privacy

Mục đích: Tài khoản/phiên/hồ sơ/quyền riêng tư, thao tác /me/privacy. Auth: Bearer session hợp lệ. Success 200.

File: `server/src/domain/identity/index.ts` → `server/src/domain/identity/service.ts` → `server/src/domain/identity/repository.ts` hoặc port. Dependency: Không trực tiếp (UserPublic qua AccessPort N1). Test: `server/tests/domain/identity.integration.test.ts`, thêm security/call-races theo chức năng; chạy npm run test:smoke:n1 hoặc gọi Postman request cùng method/path trên demo có auth.

Request ví dụ (pathID thay bằng dữ liệu thật):

```json
{
  "method": "PATCH",
  "path": "/me/privacy",
  "body": {
    "profileVisibility": "EVERYONE"
  }
}
```

Response ví dụ contract (success thực tế dùng UUID/time/token server cấp):

```json
{
  "status": 200,
  "body": {
    "data": {
      "profileVisibility": "EVERYONE",
      "activityVisible": false
    },
    "requestId": "req-demo-001"
  }
}
```

Lỗi có thể gặp: AUTH_REQUIRED, SESSION_REVOKED, ALREADY_EXISTS, VALIDATION_ERROR, TOKEN_EXPIRED/AUTH_REQUIRED cho protected, INVALID_CURSOR khi querycursor sai, RATE_LIMITED, SERVICE_UNAVAILABLE khi dependency thiếu/lỗi. Ví dụ error:

```json
{
  "error": {
    "code": "AUTH_REQUIRED",
    "message": "Ví dụ lỗi; client xử lý code",
    "fields": null
  },
  "requestId": "req-example"
}
```

## GET /api/v1/users

Tham số `q` tìm theo tên hiển thị hoặc username, bỏ qua hoa thường và ưu tiên username trùng khớp. Có thể thêm `@` trước username. Kết quả tìm kiếm và hồ sơ công khai có thêm `relationship` khi đã là bạn (`FRIENDS`) hoặc có lời mời đang chờ (`INCOMING`, `OUTGOING`).

`POST /auth/register` và `PATCH /me` nhận `username` tùy chọn dài 3–30 ký tự gồm chữ cái ASCII, chữ số, dấu gạch dưới và dấu chấm (trừ ký tự đầu). Server lưu chữ thường, trả 409 khi trùng và tự cấp username khi đăng ký bỏ trống.

Mục đích: Tìm người/bạn bè/chặn/activity, thao tác /users. Auth: Bearer session hợp lệ. Success 200.

File: `server/src/domain/social/index.ts` → `server/src/domain/social/service.ts` → `server/src/domain/social/repository.ts` hoặc port. Dependency: Không trực tiếp (UserPublic qua AccessPort N1). Test: `server/tests/domain/social-groups-polls.integration.test.ts`, thêm security/call-races theo chức năng; chạy npm run test:smoke:n1 hoặc gọi Postman request cùng method/path trên demo có auth.

Request ví dụ (pathID thay bằng dữ liệu thật):

```json
{
  "method": "GET",
  "path": "/users",
  "query": {}
}
```

Response ví dụ contract (success thực tế dùng UUID/time/token server cấp):

```json
{
  "status": 200,
  "body": {
    "data": {
      "items": [],
      "nextCursor": null
    },
    "requestId": "req-demo-001"
  }
}
```

Lỗi có thể gặp: NOT_FOUND, ACCESS_DENIED, USER_BLOCKED, ALREADY_EXISTS, STATE_CONFLICT, TOKEN_EXPIRED/AUTH_REQUIRED cho protected, INVALID_CURSOR khi querycursor sai, RATE_LIMITED, SERVICE_UNAVAILABLE khi dependency thiếu/lỗi. Ví dụ error:

```json
{
  "error": {
    "code": "NOT_FOUND",
    "message": "Ví dụ lỗi; client xử lý code",
    "fields": null
  },
  "requestId": "req-example"
}
```

## GET /api/v1/users/{userId}

Mục đích: Tìm người/bạn bè/chặn/activity, thao tác /users/{userId}. Auth: Bearer session hợp lệ. Success 200.

File: `server/src/domain/social/index.ts` → `server/src/domain/social/service.ts` → `server/src/domain/social/repository.ts` hoặc port. Dependency: Không trực tiếp (UserPublic qua AccessPort N1). Test: `server/tests/domain/social-groups-polls.integration.test.ts`, thêm security/call-races theo chức năng; chạy npm run test:smoke:n1 hoặc gọi Postman request cùng method/path trên demo có auth.

Request ví dụ (pathID thay bằng dữ liệu thật):

```json
{
  "method": "GET",
  "path": "/users/11111111-1111-4111-8111-111111111111"
}
```

Response ví dụ contract (success thực tế dùng UUID/time/token server cấp):

```json
{
  "status": 200,
  "body": {
    "data": {
      "id": "11111111-1111-4111-8111-111111111111",
      "displayName": "example",
      "avatarAttachmentId": null,
      "bio": null
    },
    "requestId": "req-demo-001"
  }
}
```

Lỗi có thể gặp: NOT_FOUND, ACCESS_DENIED, USER_BLOCKED, ALREADY_EXISTS, STATE_CONFLICT, TOKEN_EXPIRED/AUTH_REQUIRED cho protected, INVALID_CURSOR khi querycursor sai, RATE_LIMITED, SERVICE_UNAVAILABLE khi dependency thiếu/lỗi. Ví dụ error:

```json
{
  "error": {
    "code": "NOT_FOUND",
    "message": "Ví dụ lỗi; client xử lý code",
    "fields": null
  },
  "requestId": "req-example"
}
```

## GET /api/v1/users/{userId}/activity

Mục đích: Tìm người/bạn bè/chặn/activity, thao tác /users/{userId}/activity. Auth: Bearer session hợp lệ. Success 200.

File: `server/src/domain/social/index.ts` → `server/src/domain/social/service.ts` → `server/src/domain/social/repository.ts` hoặc port. Dependency: PresencePort (khi policy cho phép). Test: `server/tests/domain/social-groups-polls.integration.test.ts`, thêm security/call-races theo chức năng; chạy npm run test:smoke:n1 hoặc gọi Postman request cùng method/path trên demo có auth.

Request ví dụ (pathID thay bằng dữ liệu thật):

```json
{
  "method": "GET",
  "path": "/users/11111111-1111-4111-8111-111111111111/activity"
}
```

Response ví dụ contract (success thực tế dùng UUID/time/token server cấp):

```json
{
  "status": 200,
  "body": {
    "data": {
      "userId": "11111111-1111-4111-8111-111111111111",
      "state": "ONLINE",
      "lastSeenAt": null
    },
    "requestId": "req-demo-001"
  }
}
```

Lỗi có thể gặp: NOT_FOUND, ACCESS_DENIED, USER_BLOCKED, ALREADY_EXISTS, STATE_CONFLICT, TOKEN_EXPIRED/AUTH_REQUIRED cho protected, INVALID_CURSOR khi querycursor sai, RATE_LIMITED, SERVICE_UNAVAILABLE khi dependency thiếu/lỗi. Ví dụ error:

```json
{
  "error": {
    "code": "NOT_FOUND",
    "message": "Ví dụ lỗi; client xử lý code",
    "fields": null
  },
  "requestId": "req-example"
}
```

## POST /api/v1/friend-requests

Mục đích: Tìm người/bạn bè/chặn/activity, thao tác /friend-requests. Auth: Bearer session hợp lệ. Success 201.

File: `server/src/domain/social/index.ts` → `server/src/domain/social/service.ts` → `server/src/domain/social/repository.ts` hoặc port. Dependency: Không trực tiếp (UserPublic qua AccessPort N1). Test: `server/tests/domain/social-groups-polls.integration.test.ts`, thêm security/call-races theo chức năng; chạy npm run test:smoke:n1 hoặc gọi Postman request cùng method/path trên demo có auth.

Request ví dụ (pathID thay bằng dữ liệu thật):

```json
{
  "method": "POST",
  "path": "/friend-requests",
  "body": {
    "targetUserId": "22222222-2222-4222-8222-222222222222"
  }
}
```

Response ví dụ contract (success thực tế dùng UUID/time/token server cấp):

```json
{
  "status": 201,
  "body": {
    "data": {
      "id": "11111111-1111-4111-8111-111111111111",
      "from": {
        "id": "11111111-1111-4111-8111-111111111111",
        "displayName": "example",
        "avatarAttachmentId": null,
        "bio": null
      },
      "to": {
        "id": "22222222-2222-4222-8222-222222222222",
        "displayName": "Bob",
        "avatarAttachmentId": null,
        "bio": null
      },
      "status": "PENDING",
      "createdAt": "2026-12-07T08:30:00Z"
    },
    "requestId": "req-demo-001"
  }
}
```

Lỗi có thể gặp: NOT_FOUND, ACCESS_DENIED, USER_BLOCKED, ALREADY_EXISTS, STATE_CONFLICT, TOKEN_EXPIRED/AUTH_REQUIRED cho protected, INVALID_CURSOR khi querycursor sai, RATE_LIMITED, SERVICE_UNAVAILABLE khi dependency thiếu/lỗi. Ví dụ error:

```json
{
  "error": {
    "code": "NOT_FOUND",
    "message": "Ví dụ lỗi; client xử lý code",
    "fields": null
  },
  "requestId": "req-example"
}
```

## GET /api/v1/friend-requests

Thêm `status=PENDING` để chỉ lấy lời mời đang chờ xử lý. Bỏ qua tham số này để lấy cả lịch sử.

Mục đích: Tìm người/bạn bè/chặn/activity, thao tác /friend-requests. Auth: Bearer session hợp lệ. Success 200.

File: `server/src/domain/social/index.ts` → `server/src/domain/social/service.ts` → `server/src/domain/social/repository.ts` hoặc port. Dependency: Không trực tiếp (UserPublic qua AccessPort N1). Test: `server/tests/domain/social-groups-polls.integration.test.ts`, thêm security/call-races theo chức năng; chạy npm run test:smoke:n1 hoặc gọi Postman request cùng method/path trên demo có auth.

Request ví dụ (pathID thay bằng dữ liệu thật):

```json
{
  "method": "GET",
  "path": "/friend-requests",
  "query": {
    "direction": "incoming"
  }
}
```

Response ví dụ contract (success thực tế dùng UUID/time/token server cấp):

```json
{
  "status": 200,
  "body": {
    "data": {
      "items": [],
      "nextCursor": null
    },
    "requestId": "req-demo-001"
  }
}
```

Lỗi có thể gặp: NOT_FOUND, ACCESS_DENIED, USER_BLOCKED, ALREADY_EXISTS, STATE_CONFLICT, TOKEN_EXPIRED/AUTH_REQUIRED cho protected, INVALID_CURSOR khi querycursor sai, RATE_LIMITED, SERVICE_UNAVAILABLE khi dependency thiếu/lỗi. Ví dụ error:

```json
{
  "error": {
    "code": "NOT_FOUND",
    "message": "Ví dụ lỗi; client xử lý code",
    "fields": null
  },
  "requestId": "req-example"
}
```

## PUT /api/v1/friend-requests/{id}

Mục đích: Tìm người/bạn bè/chặn/activity, thao tác /friend-requests/{id}. Auth: Bearer session hợp lệ. Success 200.

File: `server/src/domain/social/index.ts` → `server/src/domain/social/service.ts` → `server/src/domain/social/repository.ts` hoặc port. Dependency: Không trực tiếp (UserPublic qua AccessPort N1). Test: `server/tests/domain/social-groups-polls.integration.test.ts`, thêm security/call-races theo chức năng; chạy npm run test:smoke:n1 hoặc gọi Postman request cùng method/path trên demo có auth.

Request ví dụ (pathID thay bằng dữ liệu thật):

```json
{
  "method": "PUT",
  "path": "/friend-requests/11111111-1111-4111-8111-111111111111",
  "body": {
    "action": "ACCEPT"
  }
}
```

Response ví dụ contract (success thực tế dùng UUID/time/token server cấp):

```json
{
  "status": 200,
  "body": {
    "data": {
      "id": "11111111-1111-4111-8111-111111111111",
      "from": {
        "id": "11111111-1111-4111-8111-111111111111",
        "displayName": "example",
        "avatarAttachmentId": null,
        "bio": null
      },
      "to": {
        "id": "22222222-2222-4222-8222-222222222222",
        "displayName": "Bob",
        "avatarAttachmentId": null,
        "bio": null
      },
      "status": "ACCEPTED",
      "createdAt": "2026-12-07T08:30:00Z"
    },
    "requestId": "req-demo-001"
  }
}
```

Lỗi có thể gặp: NOT_FOUND, ACCESS_DENIED, USER_BLOCKED, ALREADY_EXISTS, STATE_CONFLICT, TOKEN_EXPIRED/AUTH_REQUIRED cho protected, INVALID_CURSOR khi querycursor sai, RATE_LIMITED, SERVICE_UNAVAILABLE khi dependency thiếu/lỗi. Ví dụ error:

```json
{
  "error": {
    "code": "NOT_FOUND",
    "message": "Ví dụ lỗi; client xử lý code",
    "fields": null
  },
  "requestId": "req-example"
}
```

## GET /api/v1/friends

Mục đích: Tìm người/bạn bè/chặn/activity, thao tác /friends. Auth: Bearer session hợp lệ. Success 200.

File: `server/src/domain/social/index.ts` → `server/src/domain/social/service.ts` → `server/src/domain/social/repository.ts` hoặc port. Dependency: Không trực tiếp (UserPublic qua AccessPort N1). Test: `server/tests/domain/social-groups-polls.integration.test.ts`, thêm security/call-races theo chức năng; chạy npm run test:smoke:n1 hoặc gọi Postman request cùng method/path trên demo có auth.

Request ví dụ (pathID thay bằng dữ liệu thật):

```json
{
  "method": "GET",
  "path": "/friends",
  "query": {}
}
```

Response ví dụ contract (success thực tế dùng UUID/time/token server cấp):

```json
{
  "status": 200,
  "body": {
    "data": {
      "items": [],
      "nextCursor": null
    },
    "requestId": "req-demo-001"
  }
}
```

Lỗi có thể gặp: NOT_FOUND, ACCESS_DENIED, USER_BLOCKED, ALREADY_EXISTS, STATE_CONFLICT, TOKEN_EXPIRED/AUTH_REQUIRED cho protected, INVALID_CURSOR khi querycursor sai, RATE_LIMITED, SERVICE_UNAVAILABLE khi dependency thiếu/lỗi. Ví dụ error:

```json
{
  "error": {
    "code": "NOT_FOUND",
    "message": "Ví dụ lỗi; client xử lý code",
    "fields": null
  },
  "requestId": "req-example"
}
```

## DELETE /api/v1/friends/{userId}

Mục đích: Tìm người/bạn bè/chặn/activity, thao tác /friends/{userId}. Auth: Bearer session hợp lệ. Success 200.

File: `server/src/domain/social/index.ts` → `server/src/domain/social/service.ts` → `server/src/domain/social/repository.ts` hoặc port. Dependency: Không trực tiếp (UserPublic qua AccessPort N1). Test: `server/tests/domain/social-groups-polls.integration.test.ts`, thêm security/call-races theo chức năng; chạy npm run test:smoke:n1 hoặc gọi Postman request cùng method/path trên demo có auth.

Request ví dụ (pathID thay bằng dữ liệu thật):

```json
{
  "method": "DELETE",
  "path": "/friends/11111111-1111-4111-8111-111111111111"
}
```

Response ví dụ contract (success thực tế dùng UUID/time/token server cấp):

```json
{
  "status": 200,
  "body": {
    "data": null,
    "requestId": "req-demo-001"
  }
}
```

Lỗi có thể gặp: NOT_FOUND, ACCESS_DENIED, USER_BLOCKED, ALREADY_EXISTS, STATE_CONFLICT, TOKEN_EXPIRED/AUTH_REQUIRED cho protected, INVALID_CURSOR khi querycursor sai, RATE_LIMITED, SERVICE_UNAVAILABLE khi dependency thiếu/lỗi. Ví dụ error:

```json
{
  "error": {
    "code": "NOT_FOUND",
    "message": "Ví dụ lỗi; client xử lý code",
    "fields": null
  },
  "requestId": "req-example"
}
```

## GET /api/v1/blocks

Mục đích: Tìm người/bạn bè/chặn/activity, thao tác /blocks. Auth: Bearer session hợp lệ. Success 200.

File: `server/src/domain/social/index.ts` → `server/src/domain/social/service.ts` → `server/src/domain/social/repository.ts` hoặc port. Dependency: Không trực tiếp (UserPublic qua AccessPort N1). Test: `server/tests/domain/social-groups-polls.integration.test.ts`, thêm security/call-races theo chức năng; chạy npm run test:smoke:n1 hoặc gọi Postman request cùng method/path trên demo có auth.

Request ví dụ (pathID thay bằng dữ liệu thật):

```json
{
  "method": "GET",
  "path": "/blocks",
  "query": {}
}
```

Response ví dụ contract (success thực tế dùng UUID/time/token server cấp):

```json
{
  "status": 200,
  "body": {
    "data": {
      "items": [],
      "nextCursor": null
    },
    "requestId": "req-demo-001"
  }
}
```

Lỗi có thể gặp: NOT_FOUND, ACCESS_DENIED, USER_BLOCKED, ALREADY_EXISTS, STATE_CONFLICT, TOKEN_EXPIRED/AUTH_REQUIRED cho protected, INVALID_CURSOR khi querycursor sai, RATE_LIMITED, SERVICE_UNAVAILABLE khi dependency thiếu/lỗi. Ví dụ error:

```json
{
  "error": {
    "code": "NOT_FOUND",
    "message": "Ví dụ lỗi; client xử lý code",
    "fields": null
  },
  "requestId": "req-example"
}
```

## PUT /api/v1/blocks/{userId}

Mục đích: Tìm người/bạn bè/chặn/activity, thao tác /blocks/{userId}. Auth: Bearer session hợp lệ. Success 200.

File: `server/src/domain/social/index.ts` → `server/src/domain/social/service.ts` → `server/src/domain/social/repository.ts` hoặc port. Dependency: Không trực tiếp (UserPublic qua AccessPort N1). Test: `server/tests/domain/social-groups-polls.integration.test.ts`, thêm security/call-races theo chức năng; chạy npm run test:smoke:n1 hoặc gọi Postman request cùng method/path trên demo có auth.

Request ví dụ (pathID thay bằng dữ liệu thật):

```json
{
  "method": "PUT",
  "path": "/blocks/11111111-1111-4111-8111-111111111111",
  "body": {}
}
```

Response ví dụ contract (success thực tế dùng UUID/time/token server cấp):

```json
{
  "status": 200,
  "body": {
    "data": null,
    "requestId": "req-demo-001"
  }
}
```

Lỗi có thể gặp: NOT_FOUND, ACCESS_DENIED, USER_BLOCKED, ALREADY_EXISTS, STATE_CONFLICT, TOKEN_EXPIRED/AUTH_REQUIRED cho protected, INVALID_CURSOR khi querycursor sai, RATE_LIMITED, SERVICE_UNAVAILABLE khi dependency thiếu/lỗi. Ví dụ error:

```json
{
  "error": {
    "code": "NOT_FOUND",
    "message": "Ví dụ lỗi; client xử lý code",
    "fields": null
  },
  "requestId": "req-example"
}
```

## DELETE /api/v1/blocks/{userId}

Mục đích: Tìm người/bạn bè/chặn/activity, thao tác /blocks/{userId}. Auth: Bearer session hợp lệ. Success 200.

File: `server/src/domain/social/index.ts` → `server/src/domain/social/service.ts` → `server/src/domain/social/repository.ts` hoặc port. Dependency: Không trực tiếp (UserPublic qua AccessPort N1). Test: `server/tests/domain/social-groups-polls.integration.test.ts`, thêm security/call-races theo chức năng; chạy npm run test:smoke:n1 hoặc gọi Postman request cùng method/path trên demo có auth.

Request ví dụ (pathID thay bằng dữ liệu thật):

```json
{
  "method": "DELETE",
  "path": "/blocks/11111111-1111-4111-8111-111111111111"
}
```

Response ví dụ contract (success thực tế dùng UUID/time/token server cấp):

```json
{
  "status": 200,
  "body": {
    "data": null,
    "requestId": "req-demo-001"
  }
}
```

Lỗi có thể gặp: NOT_FOUND, ACCESS_DENIED, USER_BLOCKED, ALREADY_EXISTS, STATE_CONFLICT, TOKEN_EXPIRED/AUTH_REQUIRED cho protected, INVALID_CURSOR khi querycursor sai, RATE_LIMITED, SERVICE_UNAVAILABLE khi dependency thiếu/lỗi. Ví dụ error:

```json
{
  "error": {
    "code": "NOT_FOUND",
    "message": "Ví dụ lỗi; client xử lý code",
    "fields": null
  },
  "requestId": "req-example"
}
```

## POST /api/v1/conversations/direct

Mục đích: DIRECT/danh sách/preferences, thao tác /conversations/direct. Auth: Bearer session hợp lệ. Success 201 mới /200 khi retry cùng request.

File: `server/src/domain/conversations/index.ts` → `server/src/domain/conversations/service.ts` → `server/src/domain/conversations/repository.ts` hoặc port. Dependency: ChatSummaryPort/EventPublisher. Test: `server/tests/domain/identity.integration.test.ts`, thêm security/call-races theo chức năng; chạy npm run test:smoke:n1 hoặc gọi Postman request cùng method/path trên demo có auth.

Request ví dụ (pathID thay bằng dữ liệu thật):

```json
{
  "method": "POST",
  "path": "/conversations/direct",
  "body": {
    "peerId": "22222222-2222-4222-8222-222222222222"
  }
}
```

Response ví dụ contract (success thực tế dùng UUID/time/token server cấp):

```json
{
  "status": 201,
  "body": {
    "data": {
      "id": "11111111-1111-4111-8111-111111111111",
      "type": "DIRECT",
      "title": "example",
      "avatarAttachmentId": null,
      "peer": {
        "id": "22222222-2222-4222-8222-222222222222",
        "displayName": "Bob",
        "avatarAttachmentId": null,
        "bio": null
      },
      "myRole": null,
      "preferences": {
        "pinned": false,
        "hidden": false,
        "muted": false
      },
      "summary": {
        "conversationId": "11111111-1111-4111-8111-111111111111",
        "lastMessageId": null,
        "lastSeq": 0,
        "lastMessagePreview": null,
        "lastMessageAt": null,
        "unreadCount": 0
      },
      "createdAt": "2026-12-07T08:30:00Z"
    },
    "requestId": "req-demo-001"
  }
}
```

Lỗi có thể gặp: NOT_FOUND, ACCESS_DENIED, USER_BLOCKED, ALREADY_EXISTS, STATE_CONFLICT, TOKEN_EXPIRED/AUTH_REQUIRED cho protected, INVALID_CURSOR khi querycursor sai, RATE_LIMITED, SERVICE_UNAVAILABLE khi dependency thiếu/lỗi. Ví dụ error:

```json
{
  "error": {
    "code": "NOT_FOUND",
    "message": "Ví dụ lỗi; client xử lý code",
    "fields": null
  },
  "requestId": "req-example"
}
```

## GET /api/v1/conversations

Mục đích: DIRECT/danh sách/preferences, thao tác /conversations. Auth: Bearer session hợp lệ. Success 200.

File: `server/src/domain/conversations/index.ts` → `server/src/domain/conversations/service.ts` → `server/src/domain/conversations/repository.ts` hoặc port. Dependency: ChatSummaryPort/EventPublisher. Test: `server/tests/domain/identity.integration.test.ts`, thêm security/call-races theo chức năng; chạy npm run test:smoke:n1 hoặc gọi Postman request cùng method/path trên demo có auth.

Request ví dụ (pathID thay bằng dữ liệu thật):

```json
{
  "method": "GET",
  "path": "/conversations",
  "query": {}
}
```

Response ví dụ contract (success thực tế dùng UUID/time/token server cấp):

```json
{
  "status": 200,
  "body": {
    "data": {
      "items": [],
      "nextCursor": null
    },
    "requestId": "req-demo-001"
  }
}
```

Lỗi có thể gặp: NOT_FOUND, ACCESS_DENIED, USER_BLOCKED, ALREADY_EXISTS, STATE_CONFLICT, TOKEN_EXPIRED/AUTH_REQUIRED cho protected, INVALID_CURSOR khi querycursor sai, RATE_LIMITED, SERVICE_UNAVAILABLE khi dependency thiếu/lỗi. Ví dụ error:

```json
{
  "error": {
    "code": "NOT_FOUND",
    "message": "Ví dụ lỗi; client xử lý code",
    "fields": null
  },
  "requestId": "req-example"
}
```

## GET /api/v1/conversations/{id}

Mục đích: DIRECT/danh sách/preferences, thao tác /conversations/{id}. Auth: Bearer session hợp lệ. Success 200.

File: `server/src/domain/conversations/index.ts` → `server/src/domain/conversations/service.ts` → `server/src/domain/conversations/repository.ts` hoặc port. Dependency: ChatSummaryPort/EventPublisher. Test: `server/tests/domain/identity.integration.test.ts`, thêm security/call-races theo chức năng; chạy npm run test:smoke:n1 hoặc gọi Postman request cùng method/path trên demo có auth.

Request ví dụ (pathID thay bằng dữ liệu thật):

```json
{
  "method": "GET",
  "path": "/conversations/11111111-1111-4111-8111-111111111111"
}
```

Response ví dụ contract (success thực tế dùng UUID/time/token server cấp):

```json
{
  "status": 200,
  "body": {
    "data": {
      "id": "11111111-1111-4111-8111-111111111111",
      "type": "DIRECT",
      "title": "example",
      "avatarAttachmentId": null,
      "peer": {
        "id": "22222222-2222-4222-8222-222222222222",
        "displayName": "Bob",
        "avatarAttachmentId": null,
        "bio": null
      },
      "myRole": null,
      "preferences": {
        "pinned": false,
        "hidden": false,
        "muted": false
      },
      "summary": {
        "conversationId": "11111111-1111-4111-8111-111111111111",
        "lastMessageId": null,
        "lastSeq": 0,
        "lastMessagePreview": null,
        "lastMessageAt": null,
        "unreadCount": 0
      },
      "createdAt": "2026-12-07T08:30:00Z"
    },
    "requestId": "req-demo-001"
  }
}
```

Lỗi có thể gặp: NOT_FOUND, ACCESS_DENIED, USER_BLOCKED, ALREADY_EXISTS, STATE_CONFLICT, TOKEN_EXPIRED/AUTH_REQUIRED cho protected, INVALID_CURSOR khi querycursor sai, RATE_LIMITED, SERVICE_UNAVAILABLE khi dependency thiếu/lỗi. Ví dụ error:

```json
{
  "error": {
    "code": "NOT_FOUND",
    "message": "Ví dụ lỗi; client xử lý code",
    "fields": null
  },
  "requestId": "req-example"
}
```

## PATCH /api/v1/conversations/{id}/preferences

Mục đích: DIRECT/danh sách/preferences, thao tác /conversations/{id}/preferences. Auth: Bearer session hợp lệ. Success 200.

File: `server/src/domain/conversations/index.ts` → `server/src/domain/conversations/service.ts` → `server/src/domain/conversations/repository.ts` hoặc port. Dependency: ChatSummaryPort/EventPublisher. Test: `server/tests/domain/identity.integration.test.ts`, thêm security/call-races theo chức năng; chạy npm run test:smoke:n1 hoặc gọi Postman request cùng method/path trên demo có auth.

Request ví dụ (pathID thay bằng dữ liệu thật):

```json
{
  "method": "PATCH",
  "path": "/conversations/11111111-1111-4111-8111-111111111111/preferences",
  "body": {
    "pinned": false
  }
}
```

Response ví dụ contract (success thực tế dùng UUID/time/token server cấp):

```json
{
  "status": 200,
  "body": {
    "data": {
      "pinned": false,
      "hidden": false,
      "muted": false
    },
    "requestId": "req-demo-001"
  }
}
```

Lỗi có thể gặp: NOT_FOUND, ACCESS_DENIED, USER_BLOCKED, ALREADY_EXISTS, STATE_CONFLICT, TOKEN_EXPIRED/AUTH_REQUIRED cho protected, INVALID_CURSOR khi querycursor sai, RATE_LIMITED, SERVICE_UNAVAILABLE khi dependency thiếu/lỗi. Ví dụ error:

```json
{
  "error": {
    "code": "NOT_FOUND",
    "message": "Ví dụ lỗi; client xử lý code",
    "fields": null
  },
  "requestId": "req-example"
}
```

## POST /api/v1/groups

Mục đích: Nhóm/membership/role/owner, thao tác /groups. Auth: Bearer session hợp lệ. Success 201.

File: `server/src/domain/groups/index.ts` → `server/src/domain/groups/service.ts` → `server/src/domain/groups/repository.ts` hoặc port. Dependency: ChatSummaryPort/AttachmentPort/EventPublisher. Test: `server/tests/domain/social-groups-polls.integration.test.ts`, thêm security/call-races theo chức năng; chạy npm run test:smoke:n1 hoặc gọi Postman request cùng method/path trên demo có auth.

Request ví dụ (pathID thay bằng dữ liệu thật):

```json
{
  "method": "POST",
  "path": "/groups",
  "body": {
    "name": "example",
    "memberIds": [],
    "clientRequestId": "11111111-1111-4111-8111-111111111111"
  }
}
```

Response ví dụ contract (success thực tế dùng UUID/time/token server cấp):

```json
{
  "status": 201,
  "body": {
    "data": {
      "id": "11111111-1111-4111-8111-111111111111",
      "type": "GROUP",
      "title": "example",
      "avatarAttachmentId": null,
      "peer": null,
      "myRole": "OWNER",
      "preferences": {
        "pinned": false,
        "hidden": false,
        "muted": false
      },
      "summary": {
        "conversationId": "11111111-1111-4111-8111-111111111111",
        "lastMessageId": null,
        "lastSeq": 0,
        "lastMessagePreview": null,
        "lastMessageAt": null,
        "unreadCount": 0
      },
      "createdAt": "2026-12-07T08:30:00Z"
    },
    "requestId": "req-demo-001"
  }
}
```

Lỗi có thể gặp: NOT_FOUND, ROLE_REQUIRED, OWNER_TRANSFER_REQUIRED, USER_BLOCKED, IDEMPOTENCY_CONFLICT, TOKEN_EXPIRED/AUTH_REQUIRED cho protected, INVALID_CURSOR khi querycursor sai, RATE_LIMITED, SERVICE_UNAVAILABLE khi dependency thiếu/lỗi. Ví dụ error:

```json
{
  "error": {
    "code": "NOT_FOUND",
    "message": "Ví dụ lỗi; client xử lý code",
    "fields": null
  },
  "requestId": "req-example"
}
```

## PATCH /api/v1/groups/{id}

Mục đích: Nhóm/membership/role/owner, thao tác /groups/{id}. Auth: Bearer session hợp lệ. Success 200.

File: `server/src/domain/groups/index.ts` → `server/src/domain/groups/service.ts` → `server/src/domain/groups/repository.ts` hoặc port. Dependency: ChatSummaryPort/AttachmentPort/EventPublisher. Test: `server/tests/domain/social-groups-polls.integration.test.ts`, thêm security/call-races theo chức năng; chạy npm run test:smoke:n1 hoặc gọi Postman request cùng method/path trên demo có auth.

Request ví dụ (pathID thay bằng dữ liệu thật):

```json
{
  "method": "PATCH",
  "path": "/groups/11111111-1111-4111-8111-111111111111",
  "body": {
    "name": "example"
  }
}
```

Response ví dụ contract (success thực tế dùng UUID/time/token server cấp):

```json
{
  "status": 200,
  "body": {
    "data": {
      "id": "11111111-1111-4111-8111-111111111111",
      "type": "GROUP",
      "title": "example",
      "avatarAttachmentId": null,
      "peer": null,
      "myRole": "OWNER",
      "preferences": {
        "pinned": false,
        "hidden": false,
        "muted": false
      },
      "summary": {
        "conversationId": "11111111-1111-4111-8111-111111111111",
        "lastMessageId": null,
        "lastSeq": 0,
        "lastMessagePreview": null,
        "lastMessageAt": null,
        "unreadCount": 0
      },
      "createdAt": "2026-12-07T08:30:00Z"
    },
    "requestId": "req-demo-001"
  }
}
```

Lỗi có thể gặp: NOT_FOUND, ROLE_REQUIRED, OWNER_TRANSFER_REQUIRED, USER_BLOCKED, IDEMPOTENCY_CONFLICT, TOKEN_EXPIRED/AUTH_REQUIRED cho protected, INVALID_CURSOR khi querycursor sai, RATE_LIMITED, SERVICE_UNAVAILABLE khi dependency thiếu/lỗi. Ví dụ error:

```json
{
  "error": {
    "code": "NOT_FOUND",
    "message": "Ví dụ lỗi; client xử lý code",
    "fields": null
  },
  "requestId": "req-example"
}
```

## GET /api/v1/groups/{id}/members

Mục đích: Nhóm/membership/role/owner, thao tác /groups/{id}/members. Auth: Bearer session hợp lệ. Success 200.

File: `server/src/domain/groups/index.ts` → `server/src/domain/groups/service.ts` → `server/src/domain/groups/repository.ts` hoặc port. Dependency: ChatSummaryPort/AttachmentPort/EventPublisher. Test: `server/tests/domain/social-groups-polls.integration.test.ts`, thêm security/call-races theo chức năng; chạy npm run test:smoke:n1 hoặc gọi Postman request cùng method/path trên demo có auth.

Request ví dụ (pathID thay bằng dữ liệu thật):

```json
{
  "method": "GET",
  "path": "/groups/11111111-1111-4111-8111-111111111111/members",
  "query": {}
}
```

Response ví dụ contract (success thực tế dùng UUID/time/token server cấp):

```json
{
  "status": 200,
  "body": {
    "data": {
      "items": [],
      "nextCursor": null
    },
    "requestId": "req-demo-001"
  }
}
```

Lỗi có thể gặp: NOT_FOUND, ROLE_REQUIRED, OWNER_TRANSFER_REQUIRED, USER_BLOCKED, IDEMPOTENCY_CONFLICT, TOKEN_EXPIRED/AUTH_REQUIRED cho protected, INVALID_CURSOR khi querycursor sai, RATE_LIMITED, SERVICE_UNAVAILABLE khi dependency thiếu/lỗi. Ví dụ error:

```json
{
  "error": {
    "code": "NOT_FOUND",
    "message": "Ví dụ lỗi; client xử lý code",
    "fields": null
  },
  "requestId": "req-example"
}
```

## POST /api/v1/groups/{id}/members

Mục đích: Nhóm/membership/role/owner, thao tác /groups/{id}/members. Auth: Bearer session hợp lệ. Success 200.

File: `server/src/domain/groups/index.ts` → `server/src/domain/groups/service.ts` → `server/src/domain/groups/repository.ts` hoặc port. Dependency: ChatSummaryPort/AttachmentPort/EventPublisher. Test: `server/tests/domain/social-groups-polls.integration.test.ts`, thêm security/call-races theo chức năng; chạy npm run test:smoke:n1 hoặc gọi Postman request cùng method/path trên demo có auth.

Request ví dụ (pathID thay bằng dữ liệu thật):

```json
{
  "method": "POST",
  "path": "/groups/11111111-1111-4111-8111-111111111111/members",
  "body": {
    "userIds": [
      "11111111-1111-4111-8111-111111111111"
    ]
  }
}
```

Response ví dụ contract (success thực tế dùng UUID/time/token server cấp):

```json
{
  "status": 200,
  "body": {
    "data": {
      "members": []
    },
    "requestId": "req-demo-001"
  }
}
```

Lỗi có thể gặp: NOT_FOUND, ROLE_REQUIRED, OWNER_TRANSFER_REQUIRED, USER_BLOCKED, IDEMPOTENCY_CONFLICT, TOKEN_EXPIRED/AUTH_REQUIRED cho protected, INVALID_CURSOR khi querycursor sai, RATE_LIMITED, SERVICE_UNAVAILABLE khi dependency thiếu/lỗi. Ví dụ error:

```json
{
  "error": {
    "code": "NOT_FOUND",
    "message": "Ví dụ lỗi; client xử lý code",
    "fields": null
  },
  "requestId": "req-example"
}
```

## PATCH /api/v1/groups/{id}/members/{userId}

Mục đích: Nhóm/membership/role/owner, thao tác /groups/{id}/members/{userId}. Auth: Bearer session hợp lệ. Success 200.

File: `server/src/domain/groups/index.ts` → `server/src/domain/groups/service.ts` → `server/src/domain/groups/repository.ts` hoặc port. Dependency: ChatSummaryPort/AttachmentPort/EventPublisher. Test: `server/tests/domain/social-groups-polls.integration.test.ts`, thêm security/call-races theo chức năng; chạy npm run test:smoke:n1 hoặc gọi Postman request cùng method/path trên demo có auth.

Request ví dụ (pathID thay bằng dữ liệu thật):

```json
{
  "method": "PATCH",
  "path": "/groups/11111111-1111-4111-8111-111111111111/members/11111111-1111-4111-8111-111111111111",
  "body": {
    "role": "ADMIN"
  }
}
```

Response ví dụ contract (success thực tế dùng UUID/time/token server cấp):

```json
{
  "status": 200,
  "body": {
    "data": {
      "user": {
        "id": "11111111-1111-4111-8111-111111111111",
        "displayName": "example",
        "avatarAttachmentId": null,
        "bio": null
      },
      "role": "ADMIN",
      "joinedAt": "2026-12-07T08:30:00Z"
    },
    "requestId": "req-demo-001"
  }
}
```

Lỗi có thể gặp: NOT_FOUND, ROLE_REQUIRED, OWNER_TRANSFER_REQUIRED, USER_BLOCKED, IDEMPOTENCY_CONFLICT, TOKEN_EXPIRED/AUTH_REQUIRED cho protected, INVALID_CURSOR khi querycursor sai, RATE_LIMITED, SERVICE_UNAVAILABLE khi dependency thiếu/lỗi. Ví dụ error:

```json
{
  "error": {
    "code": "NOT_FOUND",
    "message": "Ví dụ lỗi; client xử lý code",
    "fields": null
  },
  "requestId": "req-example"
}
```

## DELETE /api/v1/groups/{id}/members/{userId}

Mục đích: Nhóm/membership/role/owner, thao tác /groups/{id}/members/{userId}. Auth: Bearer session hợp lệ. Success 200.

File: `server/src/domain/groups/index.ts` → `server/src/domain/groups/service.ts` → `server/src/domain/groups/repository.ts` hoặc port. Dependency: ChatSummaryPort/AttachmentPort/EventPublisher. Test: `server/tests/domain/social-groups-polls.integration.test.ts`, thêm security/call-races theo chức năng; chạy npm run test:smoke:n1 hoặc gọi Postman request cùng method/path trên demo có auth.

Request ví dụ (pathID thay bằng dữ liệu thật):

```json
{
  "method": "DELETE",
  "path": "/groups/11111111-1111-4111-8111-111111111111/members/11111111-1111-4111-8111-111111111111"
}
```

Response ví dụ contract (success thực tế dùng UUID/time/token server cấp):

```json
{
  "status": 200,
  "body": {
    "data": null,
    "requestId": "req-demo-001"
  }
}
```

Lỗi có thể gặp: NOT_FOUND, ROLE_REQUIRED, OWNER_TRANSFER_REQUIRED, USER_BLOCKED, IDEMPOTENCY_CONFLICT, TOKEN_EXPIRED/AUTH_REQUIRED cho protected, INVALID_CURSOR khi querycursor sai, RATE_LIMITED, SERVICE_UNAVAILABLE khi dependency thiếu/lỗi. Ví dụ error:

```json
{
  "error": {
    "code": "NOT_FOUND",
    "message": "Ví dụ lỗi; client xử lý code",
    "fields": null
  },
  "requestId": "req-example"
}
```

## PUT /api/v1/groups/{id}/owner

Mục đích: Nhóm/membership/role/owner, thao tác /groups/{id}/owner. Auth: Bearer session hợp lệ. Success 200.

File: `server/src/domain/groups/index.ts` → `server/src/domain/groups/service.ts` → `server/src/domain/groups/repository.ts` hoặc port. Dependency: ChatSummaryPort/AttachmentPort/EventPublisher. Test: `server/tests/domain/social-groups-polls.integration.test.ts`, thêm security/call-races theo chức năng; chạy npm run test:smoke:n1 hoặc gọi Postman request cùng method/path trên demo có auth.

Request ví dụ (pathID thay bằng dữ liệu thật):

```json
{
  "method": "PUT",
  "path": "/groups/11111111-1111-4111-8111-111111111111/owner",
  "body": {
    "userId": "22222222-2222-4222-8222-222222222222"
  }
}
```

Response ví dụ contract (success thực tế dùng UUID/time/token server cấp):

```json
{
  "status": 200,
  "body": {
    "data": {
      "members": []
    },
    "requestId": "req-demo-001"
  }
}
```

Lỗi có thể gặp: NOT_FOUND, ROLE_REQUIRED, OWNER_TRANSFER_REQUIRED, USER_BLOCKED, IDEMPOTENCY_CONFLICT, TOKEN_EXPIRED/AUTH_REQUIRED cho protected, INVALID_CURSOR khi querycursor sai, RATE_LIMITED, SERVICE_UNAVAILABLE khi dependency thiếu/lỗi. Ví dụ error:

```json
{
  "error": {
    "code": "NOT_FOUND",
    "message": "Ví dụ lỗi; client xử lý code",
    "fields": null
  },
  "requestId": "req-example"
}
```

## POST /api/v1/groups/{id}/leave

Mục đích: Nhóm/membership/role/owner, thao tác /groups/{id}/leave. Auth: Bearer session hợp lệ. Success 200.

File: `server/src/domain/groups/index.ts` → `server/src/domain/groups/service.ts` → `server/src/domain/groups/repository.ts` hoặc port. Dependency: ChatSummaryPort/AttachmentPort/EventPublisher. Test: `server/tests/domain/social-groups-polls.integration.test.ts`, thêm security/call-races theo chức năng; chạy npm run test:smoke:n1 hoặc gọi Postman request cùng method/path trên demo có auth.

Request ví dụ (pathID thay bằng dữ liệu thật):

```json
{
  "method": "POST",
  "path": "/groups/11111111-1111-4111-8111-111111111111/leave",
  "body": {}
}
```

Response ví dụ contract (success thực tế dùng UUID/time/token server cấp):

```json
{
  "status": 200,
  "body": {
    "data": null,
    "requestId": "req-demo-001"
  }
}
```

Lỗi có thể gặp: NOT_FOUND, ROLE_REQUIRED, OWNER_TRANSFER_REQUIRED, USER_BLOCKED, IDEMPOTENCY_CONFLICT, TOKEN_EXPIRED/AUTH_REQUIRED cho protected, INVALID_CURSOR khi querycursor sai, RATE_LIMITED, SERVICE_UNAVAILABLE khi dependency thiếu/lỗi. Ví dụ error:

```json
{
  "error": {
    "code": "NOT_FOUND",
    "message": "Ví dụ lỗi; client xử lý code",
    "fields": null
  },
  "requestId": "req-example"
}
```

## POST /api/v1/conversations/{id}/polls

Mục đích: Bình chọn/lựa chọn/phiếu/kết quả, thao tác /conversations/{id}/polls. Auth: Bearer session hợp lệ. Success 201.

File: `server/src/domain/polls/index.ts` → `server/src/domain/polls/service.ts` → `server/src/domain/polls/repository.ts` hoặc port. Dependency: MessageCommands/EventPublisher. Test: `server/tests/domain/social-groups-polls.integration.test.ts`, thêm security/call-races theo chức năng; chạy npm run test:smoke:n1 hoặc gọi Postman request cùng method/path trên demo có auth.

Request ví dụ (pathID thay bằng dữ liệu thật):

```json
{
  "method": "POST",
  "path": "/conversations/11111111-1111-4111-8111-111111111111/polls",
  "body": {
    "question": "example",
    "options": [
      "Sáng",
      "Chiều"
    ],
    "clientMessageId": "11111111-1111-4111-8111-111111111111"
  }
}
```

Response ví dụ contract (success thực tế dùng UUID/time/token server cấp):

```json
{
  "status": 201,
  "body": {
    "data": {
      "poll": {
        "id": "11111111-1111-4111-8111-111111111111",
        "conversationId": "11111111-1111-4111-8111-111111111111",
        "creatorId": "11111111-1111-4111-8111-111111111111",
        "question": "example",
        "options": [
          {
            "id": "88888888-8888-4888-8888-888888888888",
            "text": "example",
            "voteCount": 0
          },
          {
            "id": "99999999-9999-4999-8999-999999999999",
            "text": "example",
            "voteCount": 0
          }
        ],
        "myOptionId": null,
        "totalVoters": 0,
        "closed": false,
        "version": 1,
        "createdAt": "2026-12-07T08:30:00Z"
      },
      "message": {
        "id": "11111111-1111-4111-8111-111111111111",
        "clientMessageId": "11111111-1111-4111-8111-111111111111",
        "conversationId": "11111111-1111-4111-8111-111111111111",
        "senderId": "11111111-1111-4111-8111-111111111111",
        "seq": 1,
        "type": "POLL",
        "text": null,
        "attachments": [],
        "pollId": "11111111-1111-4111-8111-111111111111",
        "replyTo": null,
        "forwarded": false,
        "recalled": false,
        "reactions": [],
        "pinned": false,
        "receiptCounts": {
          "recipientCount": 0,
          "deliveredCount": 0,
          "readCount": 0
        },
        "createdAt": "2026-12-07T08:30:00Z",
        "revision": 1
      }
    },
    "requestId": "req-demo-001"
  }
}
```

Lỗi có thể gặp: NOT_FOUND, ROLE_REQUIRED, POLL_CLOSED, IDEMPOTENCY_CONFLICT, TOKEN_EXPIRED/AUTH_REQUIRED cho protected, INVALID_CURSOR khi querycursor sai, RATE_LIMITED, SERVICE_UNAVAILABLE khi dependency thiếu/lỗi. Ví dụ error:

```json
{
  "error": {
    "code": "NOT_FOUND",
    "message": "Ví dụ lỗi; client xử lý code",
    "fields": null
  },
  "requestId": "req-example"
}
```

## GET /api/v1/polls/{pollId}

Mục đích: Bình chọn/lựa chọn/phiếu/kết quả, thao tác /polls/{pollId}. Auth: Bearer session hợp lệ. Success 200.

File: `server/src/domain/polls/index.ts` → `server/src/domain/polls/service.ts` → `server/src/domain/polls/repository.ts` hoặc port. Dependency: MessageCommands/EventPublisher. Test: `server/tests/domain/social-groups-polls.integration.test.ts`, thêm security/call-races theo chức năng; chạy npm run test:smoke:n1 hoặc gọi Postman request cùng method/path trên demo có auth.

Request ví dụ (pathID thay bằng dữ liệu thật):

```json
{
  "method": "GET",
  "path": "/polls/11111111-1111-4111-8111-111111111111"
}
```

Response ví dụ contract (success thực tế dùng UUID/time/token server cấp):

```json
{
  "status": 200,
  "body": {
    "data": {
      "id": "11111111-1111-4111-8111-111111111111",
      "conversationId": "11111111-1111-4111-8111-111111111111",
      "creatorId": "11111111-1111-4111-8111-111111111111",
      "question": "example",
      "options": [
        {
          "id": "88888888-8888-4888-8888-888888888888",
          "text": "example",
          "voteCount": 0
        },
        {
          "id": "99999999-9999-4999-8999-999999999999",
          "text": "example",
          "voteCount": 0
        }
      ],
      "myOptionId": null,
      "totalVoters": 0,
      "closed": false,
      "version": 1,
      "createdAt": "2026-12-07T08:30:00Z"
    },
    "requestId": "req-demo-001"
  }
}
```

Lỗi có thể gặp: NOT_FOUND, ROLE_REQUIRED, POLL_CLOSED, IDEMPOTENCY_CONFLICT, TOKEN_EXPIRED/AUTH_REQUIRED cho protected, INVALID_CURSOR khi querycursor sai, RATE_LIMITED, SERVICE_UNAVAILABLE khi dependency thiếu/lỗi. Ví dụ error:

```json
{
  "error": {
    "code": "NOT_FOUND",
    "message": "Ví dụ lỗi; client xử lý code",
    "fields": null
  },
  "requestId": "req-example"
}
```

## PUT /api/v1/polls/{pollId}/vote

Mục đích: Bình chọn/lựa chọn/phiếu/kết quả, thao tác /polls/{pollId}/vote. Auth: Bearer session hợp lệ. Success 200.

File: `server/src/domain/polls/index.ts` → `server/src/domain/polls/service.ts` → `server/src/domain/polls/repository.ts` hoặc port. Dependency: MessageCommands/EventPublisher. Test: `server/tests/domain/social-groups-polls.integration.test.ts`, thêm security/call-races theo chức năng; chạy npm run test:smoke:n1 hoặc gọi Postman request cùng method/path trên demo có auth.

Request ví dụ (pathID thay bằng dữ liệu thật):

```json
{
  "method": "PUT",
  "path": "/polls/11111111-1111-4111-8111-111111111111/vote",
  "body": {
    "optionId": "88888888-8888-4888-8888-888888888888"
  }
}
```

Response ví dụ contract (success thực tế dùng UUID/time/token server cấp):

```json
{
  "status": 200,
  "body": {
    "data": {
      "id": "11111111-1111-4111-8111-111111111111",
      "conversationId": "11111111-1111-4111-8111-111111111111",
      "creatorId": "11111111-1111-4111-8111-111111111111",
      "question": "example",
      "options": [
        {
          "id": "88888888-8888-4888-8888-888888888888",
          "text": "example",
          "voteCount": 1
        },
        {
          "id": "99999999-9999-4999-8999-999999999999",
          "text": "example",
          "voteCount": 0
        }
      ],
      "myOptionId": "88888888-8888-4888-8888-888888888888",
      "totalVoters": 1,
      "closed": false,
      "version": 2,
      "createdAt": "2026-12-07T08:30:00Z"
    },
    "requestId": "req-demo-001"
  }
}
```

Lỗi có thể gặp: NOT_FOUND, ROLE_REQUIRED, POLL_CLOSED, IDEMPOTENCY_CONFLICT, TOKEN_EXPIRED/AUTH_REQUIRED cho protected, INVALID_CURSOR khi querycursor sai, RATE_LIMITED, SERVICE_UNAVAILABLE khi dependency thiếu/lỗi. Ví dụ error:

```json
{
  "error": {
    "code": "NOT_FOUND",
    "message": "Ví dụ lỗi; client xử lý code",
    "fields": null
  },
  "requestId": "req-example"
}
```

## POST /api/v1/polls/{pollId}/close

Mục đích: Bình chọn/lựa chọn/phiếu/kết quả, thao tác /polls/{pollId}/close. Auth: Bearer session hợp lệ. Success 200.

File: `server/src/domain/polls/index.ts` → `server/src/domain/polls/service.ts` → `server/src/domain/polls/repository.ts` hoặc port. Dependency: MessageCommands/EventPublisher. Test: `server/tests/domain/social-groups-polls.integration.test.ts`, thêm security/call-races theo chức năng; chạy npm run test:smoke:n1 hoặc gọi Postman request cùng method/path trên demo có auth.

Request ví dụ (pathID thay bằng dữ liệu thật):

```json
{
  "method": "POST",
  "path": "/polls/11111111-1111-4111-8111-111111111111/close",
  "body": {}
}
```

Response ví dụ contract (success thực tế dùng UUID/time/token server cấp):

```json
{
  "status": 200,
  "body": {
    "data": {
      "id": "11111111-1111-4111-8111-111111111111",
      "conversationId": "11111111-1111-4111-8111-111111111111",
      "creatorId": "11111111-1111-4111-8111-111111111111",
      "question": "example",
      "options": [
        {
          "id": "88888888-8888-4888-8888-888888888888",
          "text": "example",
          "voteCount": 0
        },
        {
          "id": "99999999-9999-4999-8999-999999999999",
          "text": "example",
          "voteCount": 0
        }
      ],
      "myOptionId": null,
      "totalVoters": 0,
      "closed": true,
      "version": 2,
      "createdAt": "2026-12-07T08:30:00Z"
    },
    "requestId": "req-demo-001"
  }
}
```

Lỗi có thể gặp: NOT_FOUND, ROLE_REQUIRED, POLL_CLOSED, IDEMPOTENCY_CONFLICT, TOKEN_EXPIRED/AUTH_REQUIRED cho protected, INVALID_CURSOR khi querycursor sai, RATE_LIMITED, SERVICE_UNAVAILABLE khi dependency thiếu/lỗi. Ví dụ error:

```json
{
  "error": {
    "code": "NOT_FOUND",
    "message": "Ví dụ lỗi; client xử lý code",
    "fields": null
  },
  "requestId": "req-example"
}
```

## POST /api/v1/calls

Mục đích: Gọi1–1/lifecycle/history/ICE, thao tác /calls. Auth: Bearer session hợp lệ. Success 201 mới /200 khi retry cùng request.

File: `server/src/domain/calls/index.ts` → `server/src/domain/calls/service.ts` → `server/src/domain/calls/repository.ts` hoặc port. Dependency: EventPublisher; TURN config; heartbeat N2. Test: `server/tests/domain/calls.integration.test.ts`, thêm security/call-races theo chức năng; chạy npm run test:smoke:n1 hoặc gọi Postman request cùng method/path trên demo có auth.

Request ví dụ (pathID thay bằng dữ liệu thật):

```json
{
  "method": "POST",
  "path": "/calls",
  "body": {
    "conversationId": "11111111-1111-4111-8111-111111111111",
    "mode": "AUDIO",
    "clientRequestId": "11111111-1111-4111-8111-111111111111"
  }
}
```

Response ví dụ contract (success thực tế dùng UUID/time/token server cấp):

```json
{
  "status": 201,
  "body": {
    "data": {
      "id": "11111111-1111-4111-8111-111111111111",
      "conversationId": "11111111-1111-4111-8111-111111111111",
      "callerId": "11111111-1111-4111-8111-111111111111",
      "calleeId": "22222222-2222-4222-8222-222222222222",
      "mode": "AUDIO",
      "state": "RINGING",
      "version": 1,
      "createdAt": "2026-12-07T08:30:00Z",
      "answeredAt": null,
      "connectedAt": null,
      "endedAt": null,
      "expiresAt": "2026-12-07T08:30:45Z",
      "endReason": null,
      "endedBy": null,
      "canControl": true
    },
    "requestId": "req-demo-001"
  }
}
```

Lỗi có thể gặp: NOT_FOUND, CALL_NOT_PARTICIPANT, CALL_STATE_CONFLICT, CALL_TAKEN, USER_BUSY, IDEMPOTENCY_CONFLICT, TOKEN_EXPIRED/AUTH_REQUIRED cho protected, INVALID_CURSOR khi querycursor sai, RATE_LIMITED, SERVICE_UNAVAILABLE khi dependency thiếu/lỗi. Ví dụ error:

```json
{
  "error": {
    "code": "NOT_FOUND",
    "message": "Ví dụ lỗi; client xử lý code",
    "fields": null
  },
  "requestId": "req-example"
}
```

## GET /api/v1/calls

Mục đích: Gọi1–1/lifecycle/history/ICE, thao tác /calls. Auth: Bearer session hợp lệ. Success 200.

File: `server/src/domain/calls/index.ts` → `server/src/domain/calls/service.ts` → `server/src/domain/calls/repository.ts` hoặc port. Dependency: EventPublisher; TURN config; heartbeat N2. Test: `server/tests/domain/calls.integration.test.ts`, thêm security/call-races theo chức năng; chạy npm run test:smoke:n1 hoặc gọi Postman request cùng method/path trên demo có auth.

Request ví dụ (pathID thay bằng dữ liệu thật):

```json
{
  "method": "GET",
  "path": "/calls",
  "query": {}
}
```

Response ví dụ contract (success thực tế dùng UUID/time/token server cấp):

```json
{
  "status": 200,
  "body": {
    "data": {
      "items": [],
      "nextCursor": null
    },
    "requestId": "req-demo-001"
  }
}
```

Lỗi có thể gặp: NOT_FOUND, CALL_NOT_PARTICIPANT, CALL_STATE_CONFLICT, CALL_TAKEN, USER_BUSY, IDEMPOTENCY_CONFLICT, TOKEN_EXPIRED/AUTH_REQUIRED cho protected, INVALID_CURSOR khi querycursor sai, RATE_LIMITED, SERVICE_UNAVAILABLE khi dependency thiếu/lỗi. Ví dụ error:

```json
{
  "error": {
    "code": "NOT_FOUND",
    "message": "Ví dụ lỗi; client xử lý code",
    "fields": null
  },
  "requestId": "req-example"
}
```

## GET /api/v1/calls/{callId}

Mục đích: Gọi1–1/lifecycle/history/ICE, thao tác /calls/{callId}. Auth: Bearer session hợp lệ. Success 200.

File: `server/src/domain/calls/index.ts` → `server/src/domain/calls/service.ts` → `server/src/domain/calls/repository.ts` hoặc port. Dependency: EventPublisher; TURN config; heartbeat N2. Test: `server/tests/domain/calls.integration.test.ts`, thêm security/call-races theo chức năng; chạy npm run test:smoke:n1 hoặc gọi Postman request cùng method/path trên demo có auth.

Request ví dụ (pathID thay bằng dữ liệu thật):

```json
{
  "method": "GET",
  "path": "/calls/11111111-1111-4111-8111-111111111111"
}
```

Response ví dụ contract (success thực tế dùng UUID/time/token server cấp):

```json
{
  "status": 200,
  "body": {
    "data": {
      "id": "11111111-1111-4111-8111-111111111111",
      "conversationId": "11111111-1111-4111-8111-111111111111",
      "callerId": "11111111-1111-4111-8111-111111111111",
      "calleeId": "22222222-2222-4222-8222-222222222222",
      "mode": "AUDIO",
      "state": "RINGING",
      "version": 1,
      "createdAt": "2026-12-07T08:30:00Z",
      "answeredAt": null,
      "connectedAt": null,
      "endedAt": null,
      "expiresAt": "2026-12-07T08:30:45Z",
      "endReason": null,
      "endedBy": null,
      "canControl": true
    },
    "requestId": "req-demo-001"
  }
}
```

Lỗi có thể gặp: NOT_FOUND, CALL_NOT_PARTICIPANT, CALL_STATE_CONFLICT, CALL_TAKEN, USER_BUSY, IDEMPOTENCY_CONFLICT, TOKEN_EXPIRED/AUTH_REQUIRED cho protected, INVALID_CURSOR khi querycursor sai, RATE_LIMITED, SERVICE_UNAVAILABLE khi dependency thiếu/lỗi. Ví dụ error:

```json
{
  "error": {
    "code": "NOT_FOUND",
    "message": "Ví dụ lỗi; client xử lý code",
    "fields": null
  },
  "requestId": "req-example"
}
```

## POST /api/v1/calls/{callId}/accept

Mục đích: Gọi1–1/lifecycle/history/ICE, thao tác /calls/{callId}/accept. Auth: Bearer session hợp lệ. Success 200.

File: `server/src/domain/calls/index.ts` → `server/src/domain/calls/service.ts` → `server/src/domain/calls/repository.ts` hoặc port. Dependency: EventPublisher; TURN config; heartbeat N2. Test: `server/tests/domain/calls.integration.test.ts`, thêm security/call-races theo chức năng; chạy npm run test:smoke:n1 hoặc gọi Postman request cùng method/path trên demo có auth.

Request ví dụ (pathID thay bằng dữ liệu thật):

```json
{
  "method": "POST",
  "path": "/calls/11111111-1111-4111-8111-111111111111/accept",
  "body": {}
}
```

Response ví dụ contract (success thực tế dùng UUID/time/token server cấp):

```json
{
  "status": 200,
  "body": {
    "data": {
      "id": "11111111-1111-4111-8111-111111111111",
      "conversationId": "11111111-1111-4111-8111-111111111111",
      "callerId": "11111111-1111-4111-8111-111111111111",
      "calleeId": "22222222-2222-4222-8222-222222222222",
      "mode": "AUDIO",
      "state": "CONNECTING",
      "version": 2,
      "createdAt": "2026-12-07T08:30:00Z",
      "answeredAt": "2026-12-07T08:30:10Z",
      "connectedAt": null,
      "endedAt": null,
      "expiresAt": "2026-12-07T08:30:40Z",
      "endReason": null,
      "endedBy": null,
      "canControl": true
    },
    "requestId": "req-demo-001"
  }
}
```

Lỗi có thể gặp: NOT_FOUND, CALL_NOT_PARTICIPANT, CALL_STATE_CONFLICT, CALL_TAKEN, USER_BUSY, IDEMPOTENCY_CONFLICT, TOKEN_EXPIRED/AUTH_REQUIRED cho protected, INVALID_CURSOR khi querycursor sai, RATE_LIMITED, SERVICE_UNAVAILABLE khi dependency thiếu/lỗi. Ví dụ error:

```json
{
  "error": {
    "code": "NOT_FOUND",
    "message": "Ví dụ lỗi; client xử lý code",
    "fields": null
  },
  "requestId": "req-example"
}
```

## POST /api/v1/calls/{callId}/cancel

Mục đích: Gọi1–1/lifecycle/history/ICE, thao tác /calls/{callId}/cancel. Auth: Bearer session hợp lệ. Success 200.

File: `server/src/domain/calls/index.ts` → `server/src/domain/calls/service.ts` → `server/src/domain/calls/repository.ts` hoặc port. Dependency: EventPublisher; TURN config; heartbeat N2. Test: `server/tests/domain/calls.integration.test.ts`, thêm security/call-races theo chức năng; chạy npm run test:smoke:n1 hoặc gọi Postman request cùng method/path trên demo có auth.

Request ví dụ (pathID thay bằng dữ liệu thật):

```json
{
  "method": "POST",
  "path": "/calls/11111111-1111-4111-8111-111111111111/cancel",
  "body": {}
}
```

Response ví dụ contract (success thực tế dùng UUID/time/token server cấp):

```json
{
  "status": 200,
  "body": {
    "data": {
      "id": "11111111-1111-4111-8111-111111111111",
      "conversationId": "11111111-1111-4111-8111-111111111111",
      "callerId": "11111111-1111-4111-8111-111111111111",
      "calleeId": "22222222-2222-4222-8222-222222222222",
      "mode": "AUDIO",
      "state": "ENDED",
      "version": 3,
      "createdAt": "2026-12-07T08:30:00Z",
      "answeredAt": null,
      "connectedAt": null,
      "endedAt": "2026-12-07T08:30:20Z",
      "expiresAt": null,
      "endReason": "CANCELLED",
      "endedBy": "11111111-1111-4111-8111-111111111111",
      "canControl": false
    },
    "requestId": "req-demo-001"
  }
}
```

Lỗi có thể gặp: NOT_FOUND, CALL_NOT_PARTICIPANT, CALL_STATE_CONFLICT, CALL_TAKEN, USER_BUSY, IDEMPOTENCY_CONFLICT, TOKEN_EXPIRED/AUTH_REQUIRED cho protected, INVALID_CURSOR khi querycursor sai, RATE_LIMITED, SERVICE_UNAVAILABLE khi dependency thiếu/lỗi. Ví dụ error:

```json
{
  "error": {
    "code": "NOT_FOUND",
    "message": "Ví dụ lỗi; client xử lý code",
    "fields": null
  },
  "requestId": "req-example"
}
```

## POST /api/v1/calls/{callId}/connected

Mục đích: Gọi1–1/lifecycle/history/ICE, thao tác /calls/{callId}/connected. Auth: Bearer session hợp lệ. Success 200.

File: `server/src/domain/calls/index.ts` → `server/src/domain/calls/service.ts` → `server/src/domain/calls/repository.ts` hoặc port. Dependency: EventPublisher; TURN config; heartbeat N2. Test: `server/tests/domain/calls.integration.test.ts`, thêm security/call-races theo chức năng; chạy npm run test:smoke:n1 hoặc gọi Postman request cùng method/path trên demo có auth.

Request ví dụ (pathID thay bằng dữ liệu thật):

```json
{
  "method": "POST",
  "path": "/calls/11111111-1111-4111-8111-111111111111/connected",
  "body": {}
}
```

Response ví dụ contract (success thực tế dùng UUID/time/token server cấp):

```json
{
  "status": 200,
  "body": {
    "data": {
      "id": "11111111-1111-4111-8111-111111111111",
      "conversationId": "11111111-1111-4111-8111-111111111111",
      "callerId": "11111111-1111-4111-8111-111111111111",
      "calleeId": "22222222-2222-4222-8222-222222222222",
      "mode": "AUDIO",
      "state": "CONNECTING",
      "version": 2,
      "createdAt": "2026-12-07T08:30:00Z",
      "answeredAt": "2026-12-07T08:30:10Z",
      "connectedAt": null,
      "endedAt": null,
      "expiresAt": "2026-12-07T08:30:40Z",
      "endReason": null,
      "endedBy": null,
      "canControl": true
    },
    "requestId": "req-demo-001"
  }
}
```

Lỗi có thể gặp: NOT_FOUND, CALL_NOT_PARTICIPANT, CALL_STATE_CONFLICT, CALL_TAKEN, USER_BUSY, IDEMPOTENCY_CONFLICT, TOKEN_EXPIRED/AUTH_REQUIRED cho protected, INVALID_CURSOR khi querycursor sai, RATE_LIMITED, SERVICE_UNAVAILABLE khi dependency thiếu/lỗi. Ví dụ error:

```json
{
  "error": {
    "code": "NOT_FOUND",
    "message": "Ví dụ lỗi; client xử lý code",
    "fields": null
  },
  "requestId": "req-example"
}
```

## POST /api/v1/calls/{callId}/reject

Mục đích: Gọi1–1/lifecycle/history/ICE, thao tác /calls/{callId}/reject. Auth: Bearer session hợp lệ. Success 200.

File: `server/src/domain/calls/index.ts` → `server/src/domain/calls/service.ts` → `server/src/domain/calls/repository.ts` hoặc port. Dependency: EventPublisher; TURN config; heartbeat N2. Test: `server/tests/domain/calls.integration.test.ts`, thêm security/call-races theo chức năng; chạy npm run test:smoke:n1 hoặc gọi Postman request cùng method/path trên demo có auth.

Request ví dụ (pathID thay bằng dữ liệu thật):

```json
{
  "method": "POST",
  "path": "/calls/11111111-1111-4111-8111-111111111111/reject",
  "body": {
    "reason": "DECLINED"
  }
}
```

Response ví dụ contract (success thực tế dùng UUID/time/token server cấp):

```json
{
  "status": 200,
  "body": {
    "data": {
      "id": "11111111-1111-4111-8111-111111111111",
      "conversationId": "11111111-1111-4111-8111-111111111111",
      "callerId": "11111111-1111-4111-8111-111111111111",
      "calleeId": "22222222-2222-4222-8222-222222222222",
      "mode": "AUDIO",
      "state": "ENDED",
      "version": 3,
      "createdAt": "2026-12-07T08:30:00Z",
      "answeredAt": null,
      "connectedAt": null,
      "endedAt": "2026-12-07T08:30:20Z",
      "expiresAt": null,
      "endReason": "DECLINED",
      "endedBy": "22222222-2222-4222-8222-222222222222",
      "canControl": false
    },
    "requestId": "req-demo-001"
  }
}
```

Lỗi có thể gặp: NOT_FOUND, CALL_NOT_PARTICIPANT, CALL_STATE_CONFLICT, CALL_TAKEN, USER_BUSY, IDEMPOTENCY_CONFLICT, TOKEN_EXPIRED/AUTH_REQUIRED cho protected, INVALID_CURSOR khi querycursor sai, RATE_LIMITED, SERVICE_UNAVAILABLE khi dependency thiếu/lỗi. Ví dụ error:

```json
{
  "error": {
    "code": "NOT_FOUND",
    "message": "Ví dụ lỗi; client xử lý code",
    "fields": null
  },
  "requestId": "req-example"
}
```

## POST /api/v1/calls/{callId}/end

Mục đích: Gọi1–1/lifecycle/history/ICE, thao tác /calls/{callId}/end. Auth: Bearer session hợp lệ. Success 200.

File: `server/src/domain/calls/index.ts` → `server/src/domain/calls/service.ts` → `server/src/domain/calls/repository.ts` hoặc port. Dependency: EventPublisher; TURN config; heartbeat N2. Test: `server/tests/domain/calls.integration.test.ts`, thêm security/call-races theo chức năng; chạy npm run test:smoke:n1 hoặc gọi Postman request cùng method/path trên demo có auth.

Request ví dụ (pathID thay bằng dữ liệu thật):

```json
{
  "method": "POST",
  "path": "/calls/11111111-1111-4111-8111-111111111111/end",
  "body": {
    "reason": "HANGUP"
  }
}
```

Response ví dụ contract (success thực tế dùng UUID/time/token server cấp):

```json
{
  "status": 200,
  "body": {
    "data": {
      "id": "11111111-1111-4111-8111-111111111111",
      "conversationId": "11111111-1111-4111-8111-111111111111",
      "callerId": "11111111-1111-4111-8111-111111111111",
      "calleeId": "22222222-2222-4222-8222-222222222222",
      "mode": "AUDIO",
      "state": "ENDED",
      "version": 3,
      "createdAt": "2026-12-07T08:30:00Z",
      "answeredAt": "2026-12-07T08:30:10Z",
      "connectedAt": null,
      "endedAt": "2026-12-07T08:30:20Z",
      "expiresAt": null,
      "endReason": "HANGUP",
      "endedBy": "11111111-1111-4111-8111-111111111111",
      "canControl": false
    },
    "requestId": "req-demo-001"
  }
}
```

Lỗi có thể gặp: NOT_FOUND, CALL_NOT_PARTICIPANT, CALL_STATE_CONFLICT, CALL_TAKEN, USER_BUSY, IDEMPOTENCY_CONFLICT, TOKEN_EXPIRED/AUTH_REQUIRED cho protected, INVALID_CURSOR khi querycursor sai, RATE_LIMITED, SERVICE_UNAVAILABLE khi dependency thiếu/lỗi. Ví dụ error:

```json
{
  "error": {
    "code": "NOT_FOUND",
    "message": "Ví dụ lỗi; client xử lý code",
    "fields": null
  },
  "requestId": "req-example"
}
```

## GET /api/v1/calls/{callId}/ice-config

Mục đích: Gọi1–1/lifecycle/history/ICE, thao tác /calls/{callId}/ice-config. Auth: Bearer session hợp lệ. Success 200.

File: `server/src/domain/calls/index.ts` → `server/src/domain/calls/service.ts` → `server/src/domain/calls/repository.ts` hoặc port. Dependency: EventPublisher; TURN config; heartbeat N2. Test: `server/tests/domain/calls.integration.test.ts`, thêm security/call-races theo chức năng; chạy npm run test:smoke:n1 hoặc gọi Postman request cùng method/path trên demo có auth.

Request ví dụ (pathID thay bằng dữ liệu thật):

```json
{
  "method": "GET",
  "path": "/calls/11111111-1111-4111-8111-111111111111/ice-config"
}
```

Response ví dụ contract (success thực tế dùng UUID/time/token server cấp):

```json
{
  "status": 200,
  "body": {
    "data": {
      "iceServers": [
        {
          "urls": [
            "example"
          ]
        }
      ],
      "expiresAt": "2026-12-07T08:30:00Z"
    },
    "requestId": "req-demo-001"
  }
}
```

Lỗi có thể gặp: NOT_FOUND, CALL_NOT_PARTICIPANT, CALL_STATE_CONFLICT, CALL_TAKEN, USER_BUSY, IDEMPOTENCY_CONFLICT, TOKEN_EXPIRED/AUTH_REQUIRED cho protected, INVALID_CURSOR khi querycursor sai, RATE_LIMITED, SERVICE_UNAVAILABLE khi dependency thiếu/lỗi. Ví dụ error:

```json
{
  "error": {
    "code": "NOT_FOUND",
    "message": "Ví dụ lỗi; client xử lý code",
    "fields": null
  },
  "requestId": "req-example"
}
```

## Quy tắc nghiệp vụ cần nhớ

Refreshrotate trongTx, resetone-use/hash/expiry, không trả tokenreset; logout/password/reset revoke DB/call rồi event saucommit. Block vẫn đọc DIRECT cũ, không gửi/PIN hoặc tươngtácbạnbè, không loại khỏi nhóm. GroupOWNER phải chuyển trướcleave nếu cònngười, oldOWNER xuốngADMIN, lastleavearchive. Poll mộtphiếu/user, optionđúngpoll, versionchỉ tăngkhiđổi, createMessageCommandschungTx. Calls RINGING45s→CONNECTING30s→ACTIVE khi2sessionconnected→ENDEDterminal; signaling>30s disconnect; không MessageCALL/unread; historyduration từ connectedAt/endedAt. TURN credential ngắnhạn, đúngsession; fake không chứngminhInternet.
