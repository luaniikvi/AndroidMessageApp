import { globSync } from 'node:fs';
import { spawnSync } from 'node:child_process';

const args = process.argv.slice(2);
const mode = args[0]?.startsWith('--') ? args.shift() : undefined;
if (mode && !['--offline', '--postgres'].includes(mode)) {
  console.error('Unknown test mode');
  process.exit(1);
}
const matches = args.map(pattern => globSync(pattern));
if (!args.length || matches.some(files => !files.length)) {
  console.error('No test files matched every requested pattern');
  process.exit(1);
}
const files = [...new Set(matches.flat())].sort();
const loader = files.some(file => file.endsWith('.ts')) ? ['--import', 'tsx'] : [];
const result = spawnSync(process.execPath, [...loader, '--test', ...files], {
  stdio: 'inherit',
  env: {
    ...process.env,
    ...(mode ? { N2_TEST_POSTGRES: mode === '--postgres' ? '1' : '0' } : {}),
  },
});
if (result.error) console.error('Unable to start test runner');
process.exit(result.status ?? 1);
