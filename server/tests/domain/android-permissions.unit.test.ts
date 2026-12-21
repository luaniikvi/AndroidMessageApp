import { readFileSync } from 'node:fs';
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { signInPermissions } from '../android/permissions.js';

const manifest = readFileSync(new URL('../../../app/src/main/AndroidManifest.xml', import.meta.url), 'utf8');
const grants = new Map<string, number>();
for (const [tag] of manifest.replace(/<!--[\s\S]*?-->/g, '').matchAll(/<uses-permission\s+[^>]*>/g)) {
  const name = tag.match(/android:name="android\.permission\.([A-Z_]+)"/)?.[1];
  const max = tag.match(/android:maxSdkVersion="(\d+)"/)?.[1];
  if (name) grants.set(name, max ? Number(max) : Infinity);
}

for (const sdk of [30, 31, 32, 33, 34, 35, 36, 37]) {
  test('main APK grants only declared and applicable runtime permissions on API ' + sdk, () => {
    const requested = signInPermissions(sdk);
    assert.equal(new Set(requested).size, requested.length);
    for (const name of requested) {
      assert.ok(grants.has(name), 'Missing from AndroidManifest.xml: ' + name);
      assert.ok(sdk <= grants.get(name)!, 'Permission expired on this SDK: ' + name);
    }
    assert.ok(requested.includes('RECORD_AUDIO') && requested.includes('CAMERA'));
    assert.equal(requested.includes('READ_EXTERNAL_STORAGE'), sdk <= 32);
    assert.equal(requested.includes('READ_MEDIA_IMAGES'), sdk >= 33);
    assert.equal(requested.includes('POST_NOTIFICATIONS'), sdk >= 33);
    assert.ok(!requested.includes('READ_MEDIA_VIDEO'));
  });
}

test('malformed adb SDK output cannot silently choose legacy grants', () => {
  for (const sdk of [NaN, 0, -1, 29, 33.5, Infinity])
    assert.throws(() => signInPermissions(sdk), /Unsupported Android SDK/);
});
