/**
 * Sends one push through the same provider module the server uses, with the exact
 * token a probe stored. Proves whether FCM accepts or rejects that token.
 *
 * Usage: node ops/fcm-send-check.mjs <pushToken>
 */
import { pathToFileURL } from 'node:url';
import { loadConfig } from '../server/dist/server/src/foundation/config.js';
import { loadPushSender } from '../server/dist/server/src/push/provider.js';

const token = process.argv[2];
if (!token) {
  console.log('usage: node ops/fcm-send-check.mjs <pushToken>');
  process.exit(2);
}

// Same env the running server uses.
process.env.PUSH_PROVIDER ??= 'fcm';
process.env.FCM_PROJECT_ID ??= 'android-app-5717f';
process.env.FCM_TOKEN_PROVIDER_MODULE ??= pathToFileURL('ops/fcm-token-provider.mjs').href;
process.env.FCM_SERVICE_ACCOUNT_FILE ??= 'F:/AndroidStudioProjects/AndroidMessageApp/ops/fcm-service-account.json';

const config = loadConfig();
const send = await loadPushSender(config.push);
try {
  await send(token, { version: '1', type: 'message', eventId: crypto.randomUUID(), messageId: crypto.randomUUID(), conversationId: crypto.randomUUID() });
  console.log('RESULT fcm_send=accepted');
} catch (error) {
  console.log(`RESULT fcm_send=rejected kind=${error.pushKind ?? error.kind ?? 'unknown'} message=${String(error.message).slice(0, 70)}`);
  process.exit(1);
}
