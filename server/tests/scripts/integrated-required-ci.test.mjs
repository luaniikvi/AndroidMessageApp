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
test('required gates reject upstream failures, cancellation and skips on PR and queue', () => {
  const androidGate = script(android, 'android-required');
  for (const state of ['failure', 'skipped', 'cancelled']) {
    for (let i = 0; i < 3; i++) {
      const states = ['success', 'success', 'success']; states[i] = state;
      assert.notEqual(run(androidGate, { RESULTS: states.join(',') }), 0);
    }
  }
  assert.equal(run(androidGate, { RESULTS: 'success,success,success' }), 0);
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
test('main APK gate uses event checkout, production harness and mandatory emulator', () => {
  assert.match(android, /  pull_request:/); assert.match(android, /  merge_group:/);
  const main = android.split('  android-main-apk:')[1].split('  android-required:')[0];
  assert.doesNotMatch(main, /continue-on-error|^    if:|\sref:|chatHostRunner/m);
  assert.match(main, /npm run test:android:main/);
  assert.match(main, /TEST_DATABASE_URL: postgresql:/);
  assert.match(main, /if: always\(\)/);
  assert.match(android, /:app:assembleRelease/);
});
