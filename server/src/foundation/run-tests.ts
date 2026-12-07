import { globSync } from 'node:fs';
import { spawnSync } from 'node:child_process';

const patterns = process.argv.slice(2);
const files = [...new Set(patterns.flatMap(pattern => globSync(pattern)))].sort();
// Node --test có thể exit 0 khi glob không khớp. Thiếu test N2 phải là blocker rõ ràng.
if (!files.length) {
  console.error(`BLOCKED: no test files matched ${patterns.join(', ')}; owner implementation is required`);
  process.exit(1);
}
const result = spawnSync(process.execPath, ['--import', 'tsx', '--test', ...files], { stdio: 'inherit' });
if (result.error) console.error('Unable to start test runner');
process.exit(result.status ?? 1);
