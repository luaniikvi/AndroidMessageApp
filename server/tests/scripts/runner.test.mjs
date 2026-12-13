import { test } from 'node:test';
import assert from 'node:assert/strict';
import { mkdtempSync, writeFileSync, rmSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { spawnSync } from 'node:child_process';

test('runner rejects missing selections, propagates failures and selects DB mode', () => {
  const cwd = mkdtempSync(join(tmpdir(), 'backend-runner-'));
  const runner = fileURLToPath(new URL('../../scripts/run-tests.mjs', import.meta.url));
  // Launch like a fresh npm process, outside this test worker's IPC protocol.
  const env = { ...process.env, N2_TEST_POSTGRES: 'inherited' };
  delete env.NODE_TEST_CONTEXT;
  const run = (...args) => spawnSync(process.execPath, [runner, ...args], {
    cwd, encoding: 'utf8', env,
  });
  try {
    writeFileSync(join(cwd, 'pass.test.mjs'), "import { test } from 'node:test'; test('pass', () => {});");
    writeFileSync(join(cwd, 'fail.test.mjs'), "import { test } from 'node:test'; test('fail', () => { throw Error('expected'); });");
    writeFileSync(join(cwd, 'mode.test.mjs'), "import assert from 'node:assert/strict'; assert.equal(process.env.N2_TEST_POSTGRES, process.env.EXPECTED_MODE);");
    assert.equal(run().status, 1);
    assert.equal(run('missing*.mjs').status, 1);
    assert.equal(run('pass.test.mjs', 'missing*.mjs').status, 1);
    assert.equal(run('pass.test.mjs').status, 0);
    assert.equal(run('fail.test.mjs').status, 1);
    for (const [mode, expected] of [['--offline', '0'], ['--postgres', '1']]) {
      const result = spawnSync(process.execPath, [runner, mode, 'mode.test.mjs'], {
        cwd, encoding: 'utf8', env: { ...env, EXPECTED_MODE: expected },
      });
      assert.equal(result.status, 0, result.stdout + result.stderr);
    }
  } finally {
    rmSync(cwd, { recursive: true, force: true });
  }
});
