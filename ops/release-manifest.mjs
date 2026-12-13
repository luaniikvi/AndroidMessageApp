#!/usr/bin/env node
/**
 * OPS-08 release manifest: records exactly which artifact is handed over, and
 * states plainly when the signed artifact predates the current commit.
 *
 * Usage: node ops/release-manifest.mjs <apkPath> [outputJson]
 */
import { createHash } from 'node:crypto';
import { readFile, writeFile, stat } from 'node:fs/promises';
import { spawnSync } from 'node:child_process';
import { existsSync } from 'node:fs';

const apk = process.argv[2];
if (!apk || !existsSync(apk)) {
  console.log('usage: node ops/release-manifest.mjs <apk> [out.json]');
  process.exit(2);
}

const sha256 = createHash('sha256').update(await readFile(apk)).digest('hex');
const info = await stat(apk);

const aapt2 = process.env.AAPT2 ?? `${process.env.LOCALAPPDATA}\\Android\\Sdk\\build-tools\\36.0.0\\aapt2.exe`;
const badging = spawnSync(aapt2, ['dump', 'badging', apk], { encoding: 'utf8' });
const line = badging.stdout?.split('\n').find(entry => entry.startsWith('package:')) ?? '';
const versionCode = /versionCode='(\d+)'/.exec(line)?.[1] ?? 'unknown';
const versionName = /versionName='([^']+)'/.exec(line)?.[1] ?? 'unknown';

// A certificate digest identifies the key without exposing it.
// apksigner ships as a .bat on Windows and as a shell script elsewhere; some
// JDKs also refuse the wrapper, so fall back to invoking the jar directly.
const apkDir = aapt2.replace(/[\\/][^\\/]+$/, '');
const apksignerLib = `${apkDir}\\lib\\apksigner.jar`;
const javaBin = process.env.JAVA ?? 'java';
function readCerts() {
  const wrapper = spawnSync(aapt2.replace('aapt2.exe', 'apksigner.bat'), ['verify', '--print-certs', apk], { encoding: 'utf8' });
  const fromWrapper = /certificate SHA-256 digest: ([0-9a-f]{64})/.exec(wrapper.stdout ?? '')?.[1];
  if (fromWrapper) return fromWrapper;
  if (!existsSync(apksignerLib)) return 'unknown';
  const jar = spawnSync(javaBin, ['-jar', apksignerLib, 'verify', '--print-certs', apk], { encoding: 'utf8' });
  return /certificate SHA-256 digest: ([0-9a-f]{64})/.exec(jar.stdout ?? '')?.[1] ?? 'unknown';
}
const certSha256 = readCerts();

const git = (...args) => (spawnSync('git', args, { encoding: 'utf8' }).stdout ?? '').trim();
const buildConfig = 'app/build/generated/source/buildConfig/release/com/example/androidmessageapp/BuildConfig.java';
const source = existsSync(buildConfig) ? await readFile(buildConfig, 'utf8') : '';
const endpoint = /API_BASE_URL = "([^"]+)"/.exec(source)?.[1] ?? 'unknown';
const fcmEnabled = /FCM_ENABLED = (true|false)/.exec(source)?.[1] ?? 'unknown';

const head = git('rev-parse', 'HEAD');
const commitTime = git('show', '-s', '--format=%cI', 'HEAD');
const apkTime = info.mtime.toISOString();
// The artifact is only reproducible for the commit it was built from.
const builtAfterHead = new Date(apkTime) >= new Date(commitTime);

const manifest = {
  artifact: apk.replace(/\\/g, '/'),
  sha256,
  bytes: info.size,
  versionCode,
  versionName,
  endpoint,
  fcmEnabled,
  signingCertSha256: certSha256,
  headCommit: head,
  headCommitTime: commitTime,
  branch: git('rev-parse', '--abbrev-ref', 'HEAD'),
  artifactMtime: apkTime,
  builtAfterHead,
  caveat: builtAfterHead
    ? 'Artifact was built at or after HEAD.'
    : 'Artifact PREDATES HEAD: rebuild and re-sign before handover; do not ship this file for the current commit.',
  signing: 'TEST keystore (v3, RSA 3072) — not for Play',
};

console.log(JSON.stringify(manifest, null, 2));
const out = process.argv[3];
if (out) {
  await writeFile(out, `${JSON.stringify(manifest, null, 2)}\n`, 'utf8');
  console.log(`WROTE ${out}`);
}
process.exit(builtAfterHead ? 0 : 1);
