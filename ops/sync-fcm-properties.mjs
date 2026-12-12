#!/usr/bin/env node
/**
 * Writes Firebase client values from `app/google-services.json` into
 * `~/.gradle/gradle.properties` so `-PappPushProvider=fcm` builds stay reproducible
 * without committing the API key.
 *
 * Usage: node ops/sync-fcm-properties.mjs [--check]
 */
import { readFile, writeFile, mkdir } from 'node:fs/promises';
import { homedir } from 'node:os';
import { join } from 'node:path';
import { existsSync } from 'node:fs';

const CONFIG = 'app/google-services.json';
const PROPS = join(homedir(), '.gradle', 'gradle.properties');
const KEYS = ['appPushProvider', 'appFcmApplicationId', 'appFcmApiKey', 'appFcmProjectId', 'appFcmSenderId'];

async function values() {
  if (!existsSync(CONFIG)) throw new Error(`${CONFIG} not found; download it from the Firebase console`);
  const json = JSON.parse(await readFile(CONFIG, 'utf8'));
  const client = json.client?.[0];
  const appId = client?.client_info?.mobilesdk_app_id;
  const apiKey = client?.api_key?.[0]?.current_key;
  const projectId = json.project_info?.project_id;
  const senderId = json.project_info?.project_number;
  if (!appId || !apiKey || !projectId || !senderId) {
    throw new Error('google-services.json is missing mobilesdk_app_id/api_key/project_id/project_number');
  }
  return {
    appPushProvider: 'fcm',
    appFcmApplicationId: appId,
    appFcmApiKey: apiKey,
    appFcmProjectId: projectId,
    appFcmSenderId: String(senderId),
  };
}

const wanted = await values();
if (process.argv.includes('--check')) {
  const current = existsSync(PROPS) ? await readFile(PROPS, 'utf8') : '';
  const missing = Object.entries(wanted)
    .filter(([key, value]) => !new RegExp(`^${key}=${value.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')}$`, 'm').test(current))
    .map(([key]) => key);
  console.log(missing.length ? `MISSING ${missing.join(',')}` : 'FCM_PROPERTIES_OK');
  process.exit(missing.length ? 1 : 0);
}

await mkdir(join(homedir(), '.gradle'), { recursive: true });
const existing = existsSync(PROPS) ? await readFile(PROPS, 'utf8') : '';
const kept = existing
  .split(/\r?\n/)
  .filter(line => !KEYS.some(key => line.startsWith(`${key}=`)))
  .join('\n')
  .replace(/\n{2,}/g, '\n')
  .trim();
const block = Object.entries(wanted).map(([key, value]) => `${key}=${value}`).join('\n');
await writeFile(PROPS, `${kept ? `${kept}\n` : ''}${block}\n`, 'utf8');
console.log(`WROTE ${PROPS} (${Object.keys(wanted).length} keys; API key not printed)`);
