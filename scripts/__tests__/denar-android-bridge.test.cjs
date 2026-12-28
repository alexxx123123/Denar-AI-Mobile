const assert = require('node:assert/strict');
const { test } = require('node:test');
const fs = require('node:fs');
const path = require('node:path');
const { ACTIVITY, migrateSyncActivity, configureManifest, addDependencies } =
  require('../../plugins/denarAndroidTransforms.js');

const base = path.resolve(__dirname, '../../denar-android/app/src/main');
test('uses the original sync implementation and retains legacy preference name', () => {
  const source = fs.readFileSync(path.join(base, 'java/ai/denar/mobile/MainActivity.java'), 'utf8');
  const result = migrateSyncActivity(source);
  assert.match(result, /class DenarSyncActivity extends Activity/);
  assert.doesNotMatch(result, /getPreferences\(MODE_PRIVATE\)/);
  assert.equal((source.match(/getPreferences\(MODE_PRIVATE\)/g) || []).length,
    (result.match(/getSharedPreferences\("MainActivity", MODE_PRIVATE\)/g) || []).length);
  assert.match(result, /getNoBackupFilesDir\(\)/);
  assert.match(result, /DenarSyncActivity\.write/);
  assert.match(result, /DenarSyncActivity\.read/);
  assert.throws(() => migrateSyncActivity('unrecognized source'));
});
test('activity can only be opened inside the existing Android package', () => {
  const main = { $: { 'android:name': '.MainActivity', 'android:exported': 'true' } };
  const application = { $: {}, activity: [main] };
  configureManifest(application);
  configureManifest(application);
  assert.equal(application.$['android:allowBackup'], 'false');
  assert.equal(application.$['android:usesCleartextTraffic'], 'false');
  assert.deepEqual(application.activity[0], main);
  assert.equal(application.activity.length, 2);
  const sync = application.activity[1];
  assert.equal(sync.$['android:name'], ACTIVITY);
  assert.equal(sync.$['android:exported'], 'false');
  assert.equal(sync.$['android:theme'], '@style/DenarTheme');
  assert.equal(sync['intent-filter'], undefined);
});
test('retains dependency versions and patch is idempotent', () => {
  const gradle = addDependencies('android {}\n');
  assert.equal(addDependencies(gradle), gradle);
  const legacy = fs.readFileSync(path.join(base, '../../build.gradle'), 'utf8');
  for (const dependency of ['com.google.android.gms:play-services-auth:22.0.0', 'org.bouncycastle:bcprov-jdk18on:1.80']) {
    assert.ok(legacy.includes(dependency));
    assert.ok(gradle.includes(dependency));
  }
});

test('resolves the conflicting Bouncy Castle module in favor of the existing sync provider', () => {
  const gradle = addDependencies('android {}\n');
  assert.match(gradle, /implementation 'org\.bouncycastle:bcprov-jdk18on:1\.80'/);
  assert.match(gradle, /module\('org\.bouncycastle:bcprov-jdk15to18'\)\s*\{\s*replacedBy\('org\.bouncycastle:bcprov-jdk18on',/);
  assert.doesNotMatch(gradle, /implementation ['"]org\.bouncycastle:bcprov-jdk15to18/);
  assert.equal(addDependencies(gradle), gradle);
});
