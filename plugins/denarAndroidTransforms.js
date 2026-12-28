const ACTIVITY = 'ai.denar.mobile.DenarSyncActivity';
const DEPENDENCIES = `
 // Denar encrypted sync (same versions as the signed native preview).
 dependencies {
     implementation 'com.google.android.gms:play-services-auth:22.0.0'
     implementation 'org.bouncycastle:bcprov-jdk18on:1.80'
     // Both artifacts contain the same provider classes. Keep the newer provider
     // already used by the signed Denar sync implementation, not both JARs.
     modules {
         module('org.bouncycastle:bcprov-jdk15to18') {
             replacedBy('org.bouncycastle:bcprov-jdk18on', 'Denar sync uses the jdk18on provider')
         }
     }
 }
`;

function migrateSyncActivity(source) {
  if (!source.includes('class MainActivity extends Activity')) {
    throw new Error('Unexpected Denar sync source; review bridge migration.');
  }
  return source
    .replace(/\bMainActivity\b/g, 'DenarSyncActivity')
    .replace(/getPreferences\(MODE_PRIVATE\)/g, 'getSharedPreferences("MainActivity", MODE_PRIVATE)');
}

function configureManifest(application) {
  application.$ ??= {};
  application.$['android:allowBackup'] = 'false';
  application.$['android:usesCleartextTraffic'] = 'false';
  application.activity = (application.activity ?? []).filter(
    (item) => item.$?.['android:name'] !== ACTIVITY,
  );
  application.activity.push({
    $: {
      'android:name': ACTIVITY,
      'android:exported': 'false',
      'android:theme': '@style/DenarTheme',
      'android:windowSoftInputMode': 'adjustResize',
    },
  });
  return application;
}

function addDependencies(contents) {
  return contents.includes(DEPENDENCIES) ? contents : contents + DEPENDENCIES;
}

module.exports = { ACTIVITY, migrateSyncActivity, configureManifest, addDependencies };
