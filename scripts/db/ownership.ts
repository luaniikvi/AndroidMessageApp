import { execFileSync } from 'node:child_process';
import { matchesGlob } from 'node:path';
import { pathToFileURL } from 'node:url';

export interface OwnershipRules { version: number; rules: { branches: string[]; paths: string[] }[] }
export function assertOwnership(rules: OwnershipRules, branch: string, paths: string[]) {
  if (rules.version !== 1 || !Array.isArray(rules.rules)) throw new Error('Invalid ownership rules');
  const allowed = rules.rules.filter(rule => rule.branches.includes(branch)).flatMap(rule => rule.paths);
  const denied = paths.filter(path => !allowed.some(pattern => matchesGlob(path, pattern)));
  if (denied.length) throw new Error(`Ownership denied for ${branch}: ${denied.join(', ')}`);
}
export function checkOwnership(base: string, head: string, branch: string) {
  let rules: OwnershipRules;
  try { rules = JSON.parse(execFileSync('git', ['show', `${base}:.ownership.yml`], { encoding: 'utf8', stdio: ['ignore', 'pipe', 'pipe'] })); }
  catch { throw new Error('OWNERSHIP_BOOTSTRAP_REQUIRED: base PR lacks ownership rules. Team review/bootstrap required; PR rules cannot self-authorize.'); }
  const paths = execFileSync('git', ['diff', '--no-renames', '--name-only', '-z', `${base}...${head}`], { encoding: 'utf8' }).split('\0').filter(Boolean);
  assertOwnership(rules, branch, paths);
  console.log(`Ownership verified from base rules: ${paths.length} paths`);
}
if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  checkOwnership(process.env.OWNERSHIP_BASE ?? 'origin/main', process.env.OWNERSHIP_HEAD ?? 'HEAD', process.env.OWNERSHIP_BRANCH ?? '');
}
