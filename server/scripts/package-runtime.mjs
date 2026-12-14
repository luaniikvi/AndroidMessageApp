import { cp, mkdir, readdir } from 'node:fs/promises';

const root = new URL('../', import.meta.url);
const output = new URL('dist/', root);
await cp(new URL('schema.sql', root), new URL('server/schema.sql', output));
// Preserve source-relative imports, including gateway's Node 24 type-stripped signal.ts.
for (const directory of ['messaging', 'realtime', 'push']) {
  const source = new URL(`src/${directory}/`, root);
  const target = new URL(`server/src/${directory}/`, output);
  await mkdir(target, { recursive: true });
  for (const entry of await readdir(source)) {
    if (entry.endsWith('.mjs') || (directory === 'messaging' &&
        ['signal.ts', 'ports.ts', 'package.json', 'package-lock.json'].includes(entry))) {
      await cp(new URL(entry, source), new URL(entry, target));
    }
  }
}
for (const directory of ['common', 'domain', 'messaging']) {
  await cp(new URL(`../contracts/${directory}/`, root),
    new URL(`contracts/${directory}/`, output), { recursive: true });
}
