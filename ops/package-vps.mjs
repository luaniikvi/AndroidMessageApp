import { execFileSync } from 'node:child_process';
import { mkdirSync, statSync } from 'node:fs';
import { fileURLToPath } from 'node:url';

const cwd = fileURLToPath(new URL('../', import.meta.url));
const source = execFileSync('git', ['ls-files', '-z', 'server/src'], { cwd, encoding: 'utf8' })
  .split('\0').filter(file => /\.(ts|mts|mjs)$|\/package(-lock)?\.json$/.test(file));
if (!source.includes('server/src/bootstrap/main.ts')) throw new Error('Backend sources missing');
const files = [
  '.dockerignore', 'infra/compose.app.yml', 'infra/compose.vps.yml', 'infra/Caddyfile.luan', 'ops/.env.example', 'ops/deploy-vps.sh',
  'ops/turn-check.mjs', 'ops/fcm-token-provider.mjs', 'ops/reset-delivery.mjs',
  'server/Dockerfile', 'server/package.json', 'server/package-lock.json', 'server/schema.sql',
  'server/scripts/package-runtime.mjs', 'server/tsconfig.json', 'scripts/db/migrate.ts',
  'scripts/db/package.json', 'contracts/common/schema.json', 'contracts/domain/routes.json',
  'contracts/domain/schema.json', 'contracts/messaging/openapi.json', ...source,
];
mkdirSync(new URL('../build/', import.meta.url), { recursive: true });
const archive = 'build/messy-vps.tar.gz';
execFileSync('tar', ['-czf', archive, ...files], { cwd });
console.log(archive, statSync(new URL('../' + archive, import.meta.url)).size, 'bytes');
