import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';

const file = process.argv[2];
assert.ok(file, 'Provide resolved Expo config JSON');
const config = JSON.parse(readFileSync(file, 'utf8'));
assert.equal(config.name, 'Denar AI Preview');
assert.equal(config.android.package, 'com.denarai.mobile.preview');
assert.equal(config.scheme, 'denarai-preview');
assert.equal(config.updates.enabled, false);
assert.ok(!config.updates.url, 'No upstream OTA channel');
assert.ok(!config.extra?.eas?.projectId, 'No upstream Expo project');
assert.ok(!config.extra?.configServiceOrigin, 'No upstream cloud login');
assert.equal(config.extra?.isApkUpdatesEnabled, false);
assert.ok(Object.values(config.extra.reporting.services).every((value) => value === false));
assert.ok(!config.plugins.some((plugin) =>
  (Array.isArray(plugin) ? plugin[0] : plugin) === '@sentry/react-native/expo'
));
assert.ok(config.plugins.some((plugin) =>
  Array.isArray(plugin) && plugin[0] === './plugins/withDiagnostics' &&
  plugin[1]?.disableUpstreamUpload === true
), 'No upstream diagnostic upload credential');
const buildProperties = config.plugins.find((plugin) =>
  Array.isArray(plugin) && plugin[0] === 'expo-build-properties'
);
assert.ok(buildProperties, 'Android build properties are required');
assert.equal(buildProperties[1].android.compileSdkVersion, 37, 'Expo SDK 58 requires Android API 37');
assert.equal(buildProperties[1].android.targetSdkVersion, 36, 'Keep Android runtime target unchanged');
assert.equal(buildProperties[1].android.buildToolsVersion, '37.0.0');
console.log('Denar Android preview configuration verified');
