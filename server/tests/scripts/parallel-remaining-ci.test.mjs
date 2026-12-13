import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync, mkdtempSync, mkdirSync, writeFileSync, rmSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { spawnSync } from 'node:child_process';

const workflow = readFileSync(new URL('../../../.github/workflows/server.yml', import.meta.url), 'utf8');
const contracts = readFileSync(new URL('../../../.github/workflows/contracts.yml', import.meta.url), 'utf8');
const job = name => {
  const body = workflow.match(new RegExp(`^  ${name}:\\r?\\n([\\s\\S]*?)(?=^  [\\w-]+:|$(?![\\s\\S]))`, 'm'))?.[1];
  assert.ok(body, `missing job ${name}`);
  return body;
};
const detector = job('detect-integration-inputs');
const integration = job('backend-integration');
// Evaluate only the small expression language used by these event gates.
function evaluate(expression, values) {
  const resolved = expression.replace(/github\.(?:event_name|ref)|needs\.detect-integration-inputs\.outputs\.has_n2/g,
    key => JSON.stringify(values[key]));
  assert.match(resolved, /^[\s\w"'=|&()./-]+$/);
  return Function(`"use strict"; return (${resolved});`)();
}

test('PR merge, main and queue reach integration without a skipped ownership dependency', () => {
  assert.doesNotMatch(detector, /^    if:/m);
  assert.match(integration, /^    needs: \[server, migrations, detect-integration-inputs\]$/m);
  const gate = integration.match(/^    if: (.+)$/m)[1];
  const required = detector.match(/REQUIRE_N2: \$\{\{ (.+) \}\}/)[1];
  for (const [event, ref, requireN2] of [
    ['pull_request', 'refs/pull/42/merge', true],
    ['merge_group', 'refs/heads/gh-readonly-queue/main/test', true],
    ['push', 'refs/heads/main', true],
    ['push', 'refs/heads/feat/server-domain', false],
  ]) {
    const values = { 'github.event_name': event, 'github.ref': ref };
    assert.equal(evaluate(required, values), requireN2, event);
    assert.equal(evaluate(gate, { ...values, 'needs.detect-integration-inputs.outputs.has_n2': 'true' }), true, event);
    assert.equal(evaluate(gate, { ...values, 'needs.detect-integration-inputs.outputs.has_n2': 'false' }), false, event);
  }
  for (const name of ['server', 'migrations', 'detect-integration-inputs', 'backend-integration']) {
    assert.doesNotMatch(job(name), /^\s+ref:/m, `${name} must use event checkout (PR merge commit)`);
  }
  assert.match(job('ownership'), /git archive "\$BASE_SHA"/);
  assert.match(job('ownership'), /trusted-base\/scripts\/db\/ownership.ts/);
  assert.match(job('server'), /run: npm run test:scripts/);
  const server = job('server');
  assert.ok(server.indexOf('run: npm ci --prefix src/messaging') >= 0);
  assert.ok(server.indexOf('run: npm ci --prefix src/messaging') < server.indexOf('run: npm run test:integration'));
  assert.ok(integration.indexOf('run: npm run build') >= 0);
  assert.ok(integration.indexOf('run: npm run build') < integration.indexOf('run: npm run test:server'));
  for (const command of ['npm ci', 'npm ci --prefix src/messaging',
    'npm --prefix src/messaging run typecheck', 'npm --prefix src/messaging run contracts:check',
    'npm --prefix src/messaging test', 'npm --prefix src/messaging run test:postgres', 'npm run test:server']) {
    assert.ok(integration.includes(`run: ${command}\n`) || integration.includes(`run: ${command}\r\n`), command);
  }
  assert.match(integration, /TEST_DATABASE_URL: postgresql:/);
  assert.match(contracts, /on: \[push, pull_request, merge_group\]/);
  assert.match(contracts, /Compare OpenAPI with pull request base/);
});

test('actual CI detector fails closed for incomplete required merge candidates', () => {
  const script = detector.match(/        run: \|\r?\n([\s\S]*)/)[1].replace(/^          /gm, '');
  const cwd = mkdtempSync(join(tmpdir(), 'parallel-ci-'));
  const bash = process.platform === 'win32' ? join(process.env.ProgramFiles, 'Git/bin/bash.exe') : 'bash';
  try {
    for (const present of [0, 1, 2]) {
      mkdirSync(join(cwd, 'server/src/messaging'), { recursive: true });
      if (present >= 1) writeFileSync(join(cwd, 'server/src/messaging/package.json'), '{}');
      if (present === 2) writeFileSync(join(cwd, 'server/src/messaging/index.mjs'), '');
      for (const required of ['true', 'false']) {
        writeFileSync(join(cwd, 'output'), '');
        const result = spawnSync(bash, ['-c', script], {
          cwd, encoding: 'utf8', env: { ...process.env, REQUIRE_N2: required, GITHUB_OUTPUT: 'output' },
        });
        assert.ifError(result.error);
        assert.equal(result.status, present < 2 && required === 'true' ? 1 : 0, result.stderr);
        const output = readFileSync(join(cwd, 'output'), 'utf8');
        assert.equal(output.trim(), present === 2 ? 'has_n2=true' : required === 'true' ? '' : 'has_n2=false');
      }
    }
  } finally {
    rmSync(cwd, { recursive: true, force: true });
  }
});
