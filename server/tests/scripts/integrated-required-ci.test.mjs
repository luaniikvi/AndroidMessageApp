import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { spawnSync } from 'node:child_process';
import { join } from 'node:path';

const android = readFileSync(new URL('../../../.github/workflows/android.yml', import.meta.url), 'utf8');
const backend = readFileSync(new URL('../../../.github/workflows/server.yml', import.meta.url), 'utf8');
const bash = process.platform === 'win32' ? join(process.env.ProgramFiles, 'Git/bin/bash.exe') : 'bash';
function script(workflow, job) {
  const body = workflow.split(`  ${job}:`)[1];
  assert.match(body, /if: always\(\)/);
  return body.match(/        run: (?:\|\r?\n)?([\s\S]*)/)[1].replace(/^          /gm, '').trim();
}
function run(command, env) {
  const result = spawnSync(bash, ['-e', '-c', command], { encoding: 'utf8', env: { ...process.env, ...env } });
  assert.ifError(result.error);
  return result.status;
}
test('backend gate rejects upstream failures, cancellation and skips on PR and queue', () => {
  const backendGate = script(backend, 'backend-required');
  for (const event of ['pull_request', 'merge_group', 'push']) {
    const env = { EVENT: event, REQUIRE_N2: 'true', OWNERSHIP: event === 'pull_request' ? 'success' : 'skipped',
      SERVER: 'success', MIGRATIONS: 'success', DETECTOR: 'success', INTEGRATION: 'success' };
    assert.equal(run(backendGate, env), 0);
    for (const name of ['SERVER', 'MIGRATIONS', 'DETECTOR', 'INTEGRATION', ...(event === 'pull_request' ? ['OWNERSHIP'] : [])]) {
      for (const state of ['failure', 'skipped', 'cancelled']) assert.notEqual(run(backendGate, { ...env, [name]: state }), 0, `${event}/${name}/${state}`);
    }
  }
});
test('Android CI runs the build and social emulator checks independently', () => {
  assert.match(android, /^  pull_request:/m);
  assert.match(android, /^  merge_group:/m);
  const [build, device] = android.split('  android-device-smoke:');
  assert.match(build, /^  android:/m);
  assert.match(build, /:app:assembleRelease lint testDebugUnitTest/);
  assert.match(device, /reactivecircus\/android-emulator-runner@/);
  assert.match(device, /:app:connectedDebugAndroidTest/);
  assert.doesNotMatch(android, /continue-on-error|^    needs:|test:android:main/m);
});
