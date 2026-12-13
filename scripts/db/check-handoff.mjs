import { execFileSync } from 'node:child_process';
import { existsSync, readFileSync } from 'node:fs';
import { matchesGlob } from 'node:path';
const git = (...args) => execFileSync('git', args, { encoding: 'utf8' }).trim();
if (git('branch', '--show-current') !== 'feat/server-domain') throw new Error('Branch must be feat/server-domain');
const rules = JSON.parse(readFileSync('.ownership.yml', 'utf8')).rules.find(rule => rule.branches.includes('feat/server-domain')).paths;
const paths = git('diff', '--cached', '--name-only', '-z').split('\0').filter(Boolean);
const secrets = existsSync('infra/n1.local.env') ? readFileSync('infra/n1.local.env', 'utf8').split(/\r?\n/).map(line => line.slice(line.indexOf('=') + 1)).filter(value => value.length > 24) : [];
for (const path of paths) {
  if (!rules.some(pattern => matchesGlob(path, pattern)) || /node_modules|\/dist\/|\.local\.|\.env$/.test(path) || path.startsWith('docs/n1/input/')) throw new Error(`N1 scope denied: ${path}`);
  if (git('diff', '--cached', '--name-only', '--diff-filter=D').split('\n').includes(path)) continue;
  const content = git('show', `:${path}`);
  if (secrets.some(secret => content.includes(secret)) || /-----BEGIN (RSA |EC |OPENSSH )?PRIVATE KEY-----/.test(content)) throw new Error(`Secret found: ${path}`);
}
git('diff', '--cached', '--check');
console.log(`Local scope/secret/staged whitespace check PASS (${paths.length} paths). Base-PR ownership remains independent.`);
