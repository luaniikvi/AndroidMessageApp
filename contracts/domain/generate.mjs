// Nguồn đặc tả Mốc 0, sinh JSON Schema/OpenAPI/fixture. Không sinh implementation nghiệp vụ.
import { mkdir, writeFile } from 'node:fs/promises';
import { fileURLToPath } from 'node:url';
const commonId = 'https://contracts.androidmessageapp.local/contracts/common/schema.json';
const domainId = 'https://contracts.androidmessageapp.local/contracts/domain/schema.json';
const str = (maxLength, minLength = 1) => ({ type: 'string', minLength, ...(maxLength ? { maxLength } : {}) });
const text = max => ({ ...str(max), pattern: '\\S' });
const enumeration = (...values) => ({ type: 'string', enum: values });
const obj = (properties, required = Object.keys(properties)) => ({ type: 'object', properties, required, additionalProperties: false });
const array = (items, minItems = 0, maxItems) => ({ type: 'array', items, minItems, ...(maxItems ? { maxItems } : {}) });
const ref = name => ({ $ref: `${domainId}#/$defs/${name}` });
const scalar = name => ({ $ref: `${commonId}#/$defs/${name}` });
const nullable = schema => ({ anyOf: [schema, { type: 'null' }] });
const integer = minimum => ({ type: 'integer', minimum, maximum: Number.MAX_SAFE_INTEGER });
const boolean = { type: 'boolean' };
const uuid = scalar('UUID'), time = scalar('Timestamp');
const username = { ...str(30, 3), pattern: '^[a-zA-Z0-9_][a-zA-Z0-9_.]{2,29}$' };
const patch = properties => ({ ...obj(properties, []), minProperties: 1 });
const page = item => obj({ items: array(ref(item)), nextCursor: nullable(str()) });
const empty = obj({});
const common = {
  $schema: 'http://json-schema.org/draft-07/schema#', $id: commonId,
  $defs: {
    UUID: { type: 'string', format: 'uuid' }, Timestamp: { type: 'string', format: 'date-time', pattern: 'Z$' },
    Error: obj({ error: obj({ code: str(), message: str(), fields: nullable({ type: 'object', additionalProperties: array(str()) }) }), requestId: str() }),
    NullSuccess: obj({ data: { type: 'null' }, requestId: str() }),
    EventEnvelope: obj({ eventId: uuid, version: { const: 1 }, type: str(), occurredAt: time, conversationId: nullable(uuid), data: { type: 'object' } }),
  },
};
const defs = {
  UserPublic: obj({ id: uuid, displayName: text(50), avatarAttachmentId: nullable(uuid), bio: nullable(str(200, 0)) }),
  Privacy: obj({ profileVisibility: enumeration('EVERYONE', 'FRIENDS'), activityVisible: boolean, allowStrangerMessages: boolean, allowStrangerCalls: boolean }, ['profileVisibility', 'activityVisible']),
  ConversationPreferences: obj({ pinned: boolean, hidden: boolean, muted: boolean }),
  ConversationSummary: obj({ conversationId: uuid, lastMessageId: nullable(uuid), lastSeq: integer(0), lastMessagePreview: nullable(str(undefined, 0)), lastMessageAt: nullable(time), unreadCount: integer(0) }),
  FriendRequest: obj({ id: uuid, from: ref('UserPublic'), to: ref('UserPublic'), status: enumeration('PENDING', 'ACCEPTED', 'REJECTED', 'CANCELLED'), createdAt: time }),
  Member: obj({ user: ref('UserPublic'), role: enumeration('OWNER', 'ADMIN', 'MEMBER'), joinedAt: time }),
  PollOption: obj({ id: uuid, text: text(100), voteCount: integer(0) }),
  Poll: obj({ id: uuid, conversationId: uuid, creatorId: uuid, question: text(200), options: array(ref('PollOption'), 2, 10), myOptionId: nullable(uuid), totalVoters: integer(0), closed: boolean, version: integer(1), createdAt: time }),
  Activity: obj({ userId: uuid, state: enumeration('ONLINE', 'OFFLINE', 'UNKNOWN'), lastSeenAt: nullable(time) }),
  Attachment: obj({ id: uuid, purpose: enumeration('CHAT', 'AVATAR', 'GROUP_AVATAR'), fileName: str(), mimeType: str(), sizeBytes: integer(0), createdAt: time }),
  Call: obj({ id: uuid, conversationId: uuid, callerId: uuid, calleeId: uuid, mode: enumeration('AUDIO', 'VIDEO'), state: enumeration('RINGING', 'CONNECTING', 'ACTIVE', 'ENDED'), version: integer(1), createdAt: time, answeredAt: nullable(time), connectedAt: nullable(time), endedAt: nullable(time), expiresAt: nullable(time), endReason: nullable(enumeration('DECLINED', 'MISSED', 'CANCELLED', 'HANGUP', 'CONNECTION_FAILED', 'DISCONNECTED', 'SESSION_REVOKED', 'ACCESS_REVOKED', 'PERMISSION_DENIED')), endedBy: nullable(uuid), canControl: boolean }),
  IceConfig: obj({ iceServers: array(obj({ urls: array(str(), 1), username: str(), credential: str() }, ['urls']), 1), expiresAt: time }),
};
defs.UserSelf = obj({ ...defs.UserPublic.properties, email: { type: 'string', format: 'email' }, privacy: ref('Privacy'), createdAt: time });
defs.UserSelf.properties.username = username;
defs.UserPublic.properties.username = username;
defs.UserPublic.properties.relationship = enumeration('FRIENDS', 'INCOMING', 'OUTGOING');
defs.Session = obj({ user: ref('UserSelf'), accessToken: str(), accessExpiresAt: time, refreshToken: str(), refreshExpiresAt: time });
defs.Conversation = obj({ id: uuid, type: enumeration('DIRECT', 'GROUP'), title: str(), avatarAttachmentId: nullable(uuid), peer: nullable(ref('UserPublic')), stranger: boolean, myRole: nullable(enumeration('OWNER', 'ADMIN', 'MEMBER')), preferences: ref('ConversationPreferences'), summary: ref('ConversationSummary'), createdAt: time },
  ['id','type','title','avatarAttachmentId','peer','myRole','preferences','summary','createdAt']);
// Bản chiếu Message cho response poll, sao chép nguyên trường từ bảng DTO v1; N2 review.
defs.MessageProjection = obj({ id: uuid, clientMessageId: uuid, conversationId: uuid, senderId: uuid, seq: integer(1), type: enumeration('TEXT', 'FILE', 'POLL'), text: nullable(str(4000, 0)), attachments: array(ref('Attachment'), 0, 5), pollId: nullable(uuid), replyTo: nullable(obj({ messageId: uuid, senderId: uuid, textPreview: nullable(str(undefined, 0)), type: enumeration('TEXT', 'FILE', 'POLL'), recalled: boolean })), forwarded: boolean, recalled: boolean, reactions: array(obj({ emoji: enumeration('like', 'heart', 'laugh', 'surprise', 'sad', 'angry'), count: integer(1), mine: boolean })), pinned: boolean, receiptCounts: obj({ recipientCount: integer(0), deliveredCount: integer(0), readCount: integer(0) }), createdAt: time, revision: integer(1) });
defs.PollAnnouncement = obj({ poll: ref('Poll'), message: ref('MessageProjection') });
defs.Members = obj({ members: array(ref('Member')) });
defs.Accepted = obj({ accepted: { const: true } });
defs.Null = { type: 'null' };
for (const item of ['UserPublic', 'Conversation', 'FriendRequest', 'Member', 'Call']) defs[`Page${item}`] = page(item);

const email = { type: 'string', minLength: 3, maxLength: 320, pattern: '^\\s*[^\\s@]+@[^\\s@]+\\.[^\\s@]+\\s*$' };
const password = str(128, 8);
const paging = { cursor: str(), limit: { type: 'integer', minimum: 1, maximum: 100, default: 30 } };
const query = properties => obj(properties, []);
const queryPage = query(paging);
const operations = [];
function add(module, method, path, request, response, status = 200, isPublic = false, search) {
  const operationId = `${module}_${method.toLowerCase()}_${path.replace(/[^a-zA-Z0-9]+/g, '_')}`;
  const params = [...path.matchAll(/\{(\w+)\}/g)].map(match => match[1]);
  if (request) defs[`${operationId}Body`] = request;
  if (search) defs[`${operationId}Query`] = search;
  if (params.length) defs[`${operationId}Params`] = obj(Object.fromEntries(params.map(name => [name, uuid])));
  operations.push({ module, method, path, operationId, response, status, public: isPublic,
    ...(request ? { body: `${operationId}Body` } : {}),
    ...(search ? { query: `${operationId}Query` } : {}),
    ...(params.length ? { params: `${operationId}Params` } : {}) });
}
add('identity', 'POST', '/auth/register', obj({ email, password, displayName: text(50), username }, ['email', 'password', 'displayName']), 'Session', 201, true);
add('identity', 'POST', '/auth/login', obj({ email, password }), 'Session', 200, true);
add('identity', 'POST', '/auth/refresh', obj({ refreshToken: str() }), 'Session', 200, true);
add('identity', 'POST', '/auth/logout', empty, 'Null');
add('identity', 'POST', '/auth/password-reset/request', obj({ email }), 'Accepted', 200, true);
add('identity', 'POST', '/auth/password-reset/confirm', obj({ token: str(), newPassword: password }), 'Null', 200, true);
add('identity', 'GET', '/me', null, 'UserSelf');
add('identity', 'PATCH', '/me', patch({ displayName: text(50), username, bio: nullable(str(200, 0)), avatarAttachmentId: nullable(uuid) }), 'UserSelf');
add('identity', 'PUT', '/me/password', obj({ currentPassword: password, newPassword: password }), 'Null');
add('identity', 'PATCH', '/me/privacy', patch(defs.Privacy.properties), 'Privacy');
add('social', 'GET', '/users', null, 'PageUserPublic', 200, false, query({ ...paging, q: str(100, 0) }));
add('social', 'GET', '/users/{userId}', null, 'UserPublic');
add('social', 'GET', '/users/{userId}/activity', null, 'Activity');
add('social', 'POST', '/friend-requests', obj({ targetUserId: uuid }), 'FriendRequest', 201);
add('social', 'GET', '/friend-requests', null, 'PageFriendRequest', 200, false, obj({ ...paging, direction: enumeration('incoming', 'outgoing'), status: enumeration('PENDING') }, ['direction']));
add('social', 'PUT', '/friend-requests/{id}', obj({ action: enumeration('ACCEPT', 'REJECT', 'CANCEL') }), 'FriendRequest');
add('social', 'GET', '/friends', null, 'PageUserPublic', 200, false, queryPage);
add('social', 'DELETE', '/friends/{userId}', null, 'Null');
add('social', 'GET', '/blocks', null, 'PageUserPublic', 200, false, queryPage);
add('social', 'PUT', '/blocks/{userId}', empty, 'Null');
add('social', 'DELETE', '/blocks/{userId}', null, 'Null');
add('conversations', 'POST', '/conversations/direct', obj({ peerId: uuid }), 'Conversation', 201);
add('conversations', 'GET', '/conversations', null, 'PageConversation', 200, false, query({ ...paging, q: str(100, 0), includeHidden: { type: 'boolean', default: false } }));
add('conversations', 'GET', '/conversations/{id}', null, 'Conversation');
add('conversations', 'PATCH', '/conversations/{id}/preferences', patch(defs.ConversationPreferences.properties), 'ConversationPreferences');
add('groups', 'POST', '/groups', obj({ name: { type: 'string', pattern: '\\S' }, memberIds: { ...array(uuid, 0, 99), uniqueItems: true }, clientRequestId: uuid }), 'Conversation', 201);
add('groups', 'PATCH', '/groups/{id}', patch({ name: { type: 'string', pattern: '\\S' }, avatarAttachmentId: nullable(uuid) }), 'Conversation');
add('groups', 'GET', '/groups/{id}/members', null, 'PageMember', 200, false, queryPage);
add('groups', 'POST', '/groups/{id}/members', obj({ userIds: { ...array(uuid, 1, 99), uniqueItems: true } }), 'Members');
add('groups', 'PATCH', '/groups/{id}/members/{userId}', obj({ role: enumeration('ADMIN', 'MEMBER') }), 'Member');
add('groups', 'DELETE', '/groups/{id}/members/{userId}', null, 'Null');
add('groups', 'PUT', '/groups/{id}/owner', obj({ userId: uuid }), 'Members');
add('groups', 'POST', '/groups/{id}/leave', empty, 'Null');
add('polls', 'POST', '/conversations/{id}/polls', obj({ question: text(200), options: array(text(100), 2, 10), clientMessageId: uuid }), 'PollAnnouncement', 201);
add('polls', 'GET', '/polls/{pollId}', null, 'Poll');
add('polls', 'PUT', '/polls/{pollId}/vote', obj({ optionId: uuid }), 'Poll');
add('polls', 'POST', '/polls/{pollId}/close', empty, 'Poll');
add('calls', 'POST', '/calls', obj({ conversationId: uuid, mode: enumeration('AUDIO', 'VIDEO'), clientRequestId: uuid }), 'Call', 201);
add('calls', 'GET', '/calls', null, 'PageCall', 200, false, query({ ...paging, conversationId: uuid }));
add('calls', 'GET', '/calls/{callId}', null, 'Call');
for (const action of ['accept', 'cancel', 'connected']) add('calls', 'POST', `/calls/{callId}/${action}`, empty, 'Call');
add('calls', 'POST', '/calls/{callId}/reject', obj({ reason: enumeration('DECLINED', 'PERMISSION_DENIED') }), 'Call');
add('calls', 'POST', '/calls/{callId}/end', obj({ reason: enumeration('HANGUP', 'CONNECTION_FAILED') }), 'Call');
add('calls', 'GET', '/calls/{callId}/ice-config', null, 'IceConfig');

const events = {
  'conversation.updated': obj({ conversationId: uuid }),
  'membership.changed': obj({ conversationId: uuid, userId: uuid, action: enumeration('ADDED', 'REMOVED', 'ROLE_CHANGED') }),
  'poll.updated': obj({ pollId: uuid, version: integer(1) }),
  'session.revoked': obj({ sessionId: uuid }),
  'call.invited': obj({ callId: uuid, version: integer(1) }),
  'call.updated': obj({ callId: uuid, version: integer(1) }),
};
const signalBase = { requestId: str(), signalId: uuid, callId: uuid, negotiationId: uuid };
const signalVariants = [
  obj({ ...signalBase, type: enumeration('OFFER', 'ANSWER'), sdp: str(65536) }),
  obj({ ...signalBase, type: { const: 'ICE' }, candidate: obj({ candidate: str(4096), sdpMid: nullable(str(undefined, 0)), sdpMLineIndex: nullable(integer(0)) }) }),
];
defs.CallSignal = { oneOf: signalVariants, description: 'N2 kiểm tra thêm giới hạn UTF-8 bytes: SDP 64 KiB, candidate 4 KiB trước relay.' };
events['call.signal'] = { oneOf: signalVariants.map(variant => {
  const { requestId: _request, ...properties } = variant.properties;
  return obj({ ...properties, fromUserId: uuid });
}) };
defs.DomainEvent = { oneOf: Object.entries(events).map(([type, data]) => obj({ ...common.$defs.EventEnvelope.properties, type: { const: type }, data })) };
const domain = { $schema: common.$schema, $id: domainId, $defs: defs };

// Ví dụ xác định, không chứa token/credential thật. Dữ liệu mẫu không phải bằng chứng API đã bật.
const sampleId = '11111111-1111-4111-8111-111111111111';
function sample(schema, name = '') {
  if (schema.$ref) {
    const key = schema.$ref.split('/').at(-1);
    const value = sample(schema.$ref.startsWith(commonId) ? common.$defs[key] : defs[key], key);
    if (key === 'Call') {
      value.calleeId = '22222222-2222-4222-8222-222222222222';
      value.expiresAt = '2026-12-07T08:30:45Z';
    }
    if (key === 'Conversation') value.peer = { ...sample(ref('UserPublic')), id: '22222222-2222-4222-8222-222222222222', displayName: 'Bob' };
    if (key === 'FriendRequest') value.to = { ...value.to, id: '22222222-2222-4222-8222-222222222222', displayName: 'Bob' };
    if (key === 'Poll') value.options.forEach((option, index) => { option.id = index ? '99999999-9999-4999-8999-999999999999' : '88888888-8888-4888-8888-888888888888'; });
    return value;
  }
  if (schema.const !== undefined) return schema.const;
  if (schema.enum) return schema.enum[0];
  if (schema.anyOf) return null;
  if (schema.oneOf) return sample(schema.oneOf[0]);
  if (schema.type === 'object') return Object.fromEntries(schema.required.map(key => [key, sample(schema.properties[key], key)]));
  if (schema.type === 'array') return Array.from({ length: schema.minItems ?? 0 }, () => sample(schema.items));
  if (schema.type === 'null') return null;
  if (schema.type === 'boolean') return false;
  if (schema.type === 'integer') return schema.minimum ?? 0;
  if (schema.format === 'uuid') return sampleId;
  if (schema.format === 'date-time') return '2026-12-07T08:30:00Z';
  if (schema.format === 'email' || name === 'email') return 'alice@example.invalid';
  if (/password/i.test(name)) return 'DemoOnly-ChangeMe';
  return 'example'.padEnd(schema.minLength ?? 1, 'x');
}
const fixtures = operations.map(operation => {
  const body = operation.body ? sample(defs[operation.body]) : undefined;
  // Patch phải có ít nhất một trường; generator mẫu không tự suy ra optional.
  if (body && defs[operation.body].minProperties) {
    const [key, value] = Object.entries(defs[operation.body].properties)[0];
    body[key] = sample(value, key);
  }
  if (body?.memberIds) body.memberIds = [];
  if (body?.userIds) body.userIds = [sampleId];
  if (body?.options) body.options = ['Sáng', 'Chiều'];
  for (const key of ['peerId', 'targetUserId', 'userId']) if (body?.[key]) body[key] = '22222222-2222-4222-8222-222222222222';
  if (body?.optionId) body.optionId = '88888888-8888-4888-8888-888888888888';
  const data = sample(ref(operation.response));
  if (operation.module === 'groups' && operation.response === 'Conversation') {
    data.type = 'GROUP'; data.peer = null; data.myRole = 'OWNER'; data.title = body?.name ?? 'Nhóm demo N1';
  }
  if (operation.response === 'Member' && body?.role) data.role = body.role;
  if (operation.response === 'FriendRequest' && body?.action) data.status = { ACCEPT: 'ACCEPTED', REJECT: 'REJECTED', CANCEL: 'CANCELLED' }[body.action];
  if (operation.response === 'Poll' && body?.optionId) {
    data.myOptionId = body.optionId; data.totalVoters = 1; data.version = 2; data.options[0].voteCount = 1;
  }
  if (operation.path.endsWith('/close')) { data.closed = true; data.version = 2; }
  if (operation.response === 'Call') {
    const action = operation.path.split('/').at(-1);
    data.canControl = true;
    if (['accept', 'connected', 'end'].includes(action)) {
      data.state = 'CONNECTING'; data.answeredAt = '2026-12-07T08:30:10Z'; data.expiresAt = '2026-12-07T08:30:40Z'; data.version = 2;
    }
    if (['reject', 'cancel', 'end'].includes(action)) {
      data.state = 'ENDED'; data.endedAt = '2026-12-07T08:30:20Z'; data.expiresAt = null; data.version = 3;
      data.endReason = body?.reason ?? 'CANCELLED'; data.endedBy = action === 'reject' ? data.calleeId : data.callerId; data.canControl = false;
    }
  }
  if (operation.response === 'PollAnnouncement') {
    data.message.type = 'POLL'; data.message.pollId = data.poll.id;
    data.message.text = null; data.message.attachments = [];
  }
  return { operationId: operation.operationId, implementation: 'IMPLEMENTED_N1',
    request: { method: operation.method, path: operation.path.replace(/\{\w+\}/g, sampleId),
      ...(body ? { body } : {}), ...(operation.query ? { query: sample(defs[operation.query]) } : {}) },
    contractSuccess: { status: operation.status, body: { data, requestId: 'req-demo-001' } },
    dependencyError: { status: 503, body: { error: { code: 'SERVICE_UNAVAILABLE', message: 'Adapter phụ thuộc chưa được cấu hình hoặc không sẵn sàng', fields: null }, requestId: 'req-demo-001' } },
    authorizationError: operation.public ? null : { status: 401, body: { error: { code: 'AUTH_REQUIRED', message: 'Cần đăng nhập', fields: null }, requestId: 'req-demo-001' } },
  };
});
const paths = {};
for (const operation of operations) {
  const fixture = fixtures.find(item => item.operationId === operation.operationId);
  const parameters = [];
  for (const [where, key] of [['path', 'params'], ['query', 'query']]) {
    if (!operation[key]) continue;
    const schema = defs[operation[key]];
    for (const [name, value] of Object.entries(schema.properties)) parameters.push({ in: where, name, required: where === 'path' || schema.required.includes(name), schema: value });
  }
  const success = status => ({ description: `Contract v1 ${status}; N1 implementation, dependency N2 theo port`, content: { 'application/json': { schema: obj({ data: ref(operation.response), requestId: str() }), example: fixture.contractSuccess.body } } });
  const responses = { [operation.status]: success(operation.status) };
  if (operation.path === '/conversations/direct' || (operation.path === '/calls' && operation.method === 'POST')) responses[200] = success(200);
  for (const status of [400, 401, 403, 404, 409, 422, 429, 500, 503]) responses[status] = { description: `Lỗi HTTP ${status}; xử lý theo error.code`, content: { 'application/json': { schema: scalar('Error'), ...(status === 503 ? { example: fixture.dependencyError.body } : {}) } } };
  paths[operation.path] ??= {};
  paths[operation.path][operation.method.toLowerCase()] = { operationId: operation.operationId, tags: [operation.module], 'x-implementation': 'IMPLEMENTED_N1', security: operation.public ? [] : [{ bearerAuth: [] }], parameters,
    ...(operation.body ? { requestBody: { required: true, content: { 'application/json': { schema: ref(operation.body), example: fixture.request.body } } } } : {}), responses };
}
const openapi = { openapi: '3.1.0', info: { title: 'N1 domain API v1', version: '1.0.0' }, servers: [{ url: 'http://localhost:3101/api/v1' }], components: { securitySchemes: { bearerAuth: { type: 'http', scheme: 'bearer', bearerFormat: 'JWT' } } }, paths };
const root = new URL('../', import.meta.url);
async function save(path, value) {
  const target = new URL(path, root);
  await mkdir(fileURLToPath(new URL('.', target)), { recursive: true });
  await writeFile(target, JSON.stringify(value, null, 2) + '\n');
}
await save('common/schema.json', common);
await save('domain/schema.json', domain);
await save('domain/routes.json', operations);
const portableOpenApi = JSON.parse(JSON.stringify(openapi).replaceAll(domainId, './schema.json').replaceAll(commonId, '../common/schema.json'));
await save('domain/openapi.json', portableOpenApi);
await save('fixtures/domain/http.json', fixtures);
const user1 = sample(ref('UserPublic'));
const user2 = { ...user1, id: '22222222-2222-4222-8222-222222222222', displayName: 'Bob' };
const user3 = { ...user1, id: '33333333-3333-4333-8333-333333333333', displayName: 'Charlie' };
const user4 = { ...user1, id: '44444444-4444-4444-8444-444444444444', displayName: 'Outsider' };
const poll = sample(ref('Poll'));
const scenarios = [
  ...[user1, user2, user3, user4].map(value => ({ schema: 'UserPublic', value })),
  { schema: 'Conversation', value: { ...sample(ref('Conversation')), peer: user2 } },
  { schema: 'Conversation', value: { ...sample(ref('Conversation')), type: 'GROUP', peer: null, myRole: 'OWNER' } },
  ...['OWNER', 'ADMIN', 'MEMBER'].map((role, index) => ({ schema: 'Member', value: { user: [user1, user2, user3][index], role, joinedAt: '2026-12-07T08:30:00Z' } })),
  { schema: 'Activity', value: { userId: user2.id, state: 'UNKNOWN', lastSeenAt: null } },
  { schema: 'Poll', value: poll }, { schema: 'Poll', value: { ...poll, closed: true, version: 2 } },
  ...['AUDIO', 'VIDEO'].flatMap(mode => ['RINGING', 'CONNECTING', 'ACTIVE', 'ENDED'].map(state => {
    const value = { ...sample(ref('Call')), mode, state, version: ['RINGING', 'CONNECTING', 'ACTIVE', 'ENDED'].indexOf(state) + 1 };
    if (state !== 'RINGING') value.answeredAt = '2026-12-07T08:30:10Z';
    if (['ACTIVE', 'ENDED'].includes(state)) { value.connectedAt = '2026-12-07T08:30:15Z'; value.expiresAt = null; }
    if (state === 'ENDED') { value.endedAt = '2026-12-07T08:31:00Z'; value.endReason = 'HANGUP'; value.endedBy = user1.id; }
    return { schema: 'Call', value };
  })),
  ...defs.Call.properties.endReason.anyOf[0].enum.map(endReason => ({ schema: 'Call', value: { ...sample(ref('Call')), state: 'ENDED', version: 2, expiresAt: null, endedAt: '2026-12-07T08:30:45Z', endReason, canControl: false } })),
  ...defs.DomainEvent.oneOf.map(event => ({ schema: 'DomainEvent', value: sample(event) })),
];
await save('fixtures/domain/scenarios.json', scenarios);
const codes = {
  400: ['INVALID_CURSOR', 'INVALID_REQUEST'], 401: ['AUTH_REQUIRED', 'TOKEN_EXPIRED', 'SESSION_REVOKED'],
  403: ['ACCESS_DENIED', 'STRANGER_MESSAGES_DISABLED', 'STRANGER_CALLS_DISABLED', 'USER_BLOCKED', 'ROLE_REQUIRED', 'CALL_NOT_PARTICIPANT'], 404: ['NOT_FOUND'],
  409: ['ALREADY_EXISTS', 'IDEMPOTENCY_CONFLICT', 'POLL_CLOSED', 'OWNER_TRANSFER_REQUIRED', 'STATE_CONFLICT', 'USER_BUSY', 'CALL_TAKEN', 'CALL_STATE_CONFLICT', 'CALL_SIGNAL_STALE'],
  413: ['FILE_TOO_LARGE'], 415: ['UNSUPPORTED_FILE_TYPE'], 422: ['VALIDATION_ERROR'], 429: ['RATE_LIMITED'], 500: ['INTERNAL_ERROR'], 503: ['SERVICE_UNAVAILABLE'],
};
await save('fixtures/domain/errors.json', Object.entries(codes).flatMap(([status, values]) => values.map(code => ({ status: Number(status), body: { error: { code, message: 'Ví dụ lỗi contract, chưa phải kết quả nghiệp vụ đã triển khai', fields: code === 'VALIDATION_ERROR' ? { displayName: ['Không hợp lệ'] } : null }, requestId: 'req-demo-001' } }))));
const variables=['accessToken','refreshToken','email','password','newPassword','resetToken','peerId','targetUserId','conversationId','groupId','pollId','optionId','callId','friendRequestId','avatarAttachmentId'];
const postmanItems=operations.map(op=>{
  const fixture=fixtures.find(f=>f.operationId===op.operationId);
  const idVariable=op.module==='groups'?'groupId':op.path.startsWith('/friend-requests')?'friendRequestId':'conversationId';
  const path=op.path.replace(/\{(\w+)\}/g,(_,name)=>'{{'+(name==='id'?idVariable:name==='userId'?'targetUserId':name)+'}}');
  const payload=fixture.request.body?JSON.parse(JSON.stringify(fixture.request.body)):undefined;
  if(payload)for(const key of Object.keys(payload)){
    if(variables.includes(key))payload[key]='{{'+key+'}}';
    if(key==='currentPassword')payload[key]='{{password}}';
    if(key==='token')payload[key]='{{resetToken}}';
    if(key==='clientRequestId'||key==='clientMessageId')payload[key]='{{$guid}}';
    if(key==='memberIds'||key==='userIds')payload[key]=['{{targetUserId}}'];
  }
  const query=op.query?Object.entries(fixture.request.query??{}).map(([key,value])=>`${key}=${encodeURIComponent(value)}`).join('&'):'';
  return {name:`${op.method} ${op.path}`,request:{method:op.method,
    auth:op.public?{type:'noauth'}:{type:'bearer',bearer:[{key:'token',value:'{{accessToken}}',type:'string'}]},
    header:payload?[{key:'Content-Type',value:'application/json'}]:[],
    url:{raw:'{{baseUrl}}'+path+(query?'?'+query:''),host:['{{baseUrl}}'],path:path.slice(1).split('/'),...(query?{query:Object.entries(fixture.request.query??{}).map(([key,value])=>({key,value:String(value)}))}:{})},
    ...(payload?{body:{mode:'raw',raw:JSON.stringify(payload,null,2),options:{raw:{language:'json'}}}}:{})},
    event:[{listen:'test',script:{type:'text/javascript',exec:[
      "pm.test('JSON envelope', function () { const r=pm.response.json(); pm.expect(r.requestId).to.be.a('string'); });",
      "if(pm.response.code<300){const d=pm.response.json().data; if(d&&d.accessToken){pm.collectionVariables.set('accessToken',d.accessToken);pm.collectionVariables.set('refreshToken',d.refreshToken);}",
      ...(op.path==='/conversations/direct'?["if(d&&d.id)pm.collectionVariables.set('conversationId',d.id);"]:[]),
      ...(op.path==='/groups'?["if(d&&d.id)pm.collectionVariables.set('groupId',d.id);"]:[]),
      ...(op.path==='/friend-requests'&&op.method==='POST'?["if(d&&d.id)pm.collectionVariables.set('friendRequestId',d.id);"]:[]),
      ...(op.module==='polls'&&op.method==='POST'&&op.path.includes('/conversations/')?["if(d&&d.poll){pm.collectionVariables.set('pollId',d.poll.id);pm.collectionVariables.set('optionId',d.poll.options[0].id);}"]:[]),
      ...(op.path==='/calls'&&op.method==='POST'?["if(d&&d.id)pm.collectionVariables.set('callId',d.id);"]:[]),
      "}",
    ]}}]};
});
await save('domain/postman.json',{info:{name:'N1 Domain v1 — independent PostgreSQL/demo',schema:'https://schema.getpostman.com/json/collection/v2.1.0/collection.json'},
  variable:[{key:'baseUrl',value:'http://127.0.0.1:3101/api/v1'},...variables.map(key=>({key,value:''}))],item:postmanItems});
