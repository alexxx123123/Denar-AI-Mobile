const fs = require('node:fs/promises');
const path = require('node:path');
const { withDangerousMod, withAppBuildGradle, withAndroidManifest, AndroidConfig } =
  require('expo/config-plugins');
const { migrateSyncActivity, configureManifest, addDependencies } = require('./denarAndroidTransforms');

module.exports = function withDenarAndroid(config) {
  if (config.android?.package !== 'ai.denar.mobile') {
    throw new Error('Denar sync requires the registered Android application identity.');
  }
  config = withAppBuildGradle(config, (mod) => {
    if (mod.modResults.language !== 'groovy') throw new Error('Expected Groovy Android build.');
    mod.modResults.contents = addDependencies(mod.modResults.contents);
    return mod;
  });
  config = withAndroidManifest(config, (mod) => {
    configureManifest(AndroidConfig.Manifest.getMainApplicationOrThrow(mod.modResults));
    return mod;
  });
  return withDangerousMod(config, [
    'android',
    async (mod) => {
      const source = path.join(mod.modRequest.projectRoot, 'denar-android/app/src/main');
      const dest = path.join(mod.modRequest.platformProjectRoot, 'app/src/main');
      const relative = 'java/ai/denar/mobile';
      const javaDir = path.join(dest, relative);
      await fs.mkdir(javaDir, { recursive: true });
      for (const name of ['Api', 'Catalog', 'DeviceSecrets', 'Drive', 'Outbox', 'Wire', 'MainActivity']) {
        const content = await fs.readFile(path.join(source, relative, name + '.java'), 'utf8');
        await fs.writeFile(
          path.join(javaDir, (name === 'MainActivity' ? 'DenarSyncActivity' : name) + '.java'),
          name === 'MainActivity' ? migrateSyncActivity(content) : content,
        );
      }
      for (const [from, to] of [
        ['drawable-nodpi/denar_icon.png', 'drawable-nodpi/denar_icon.png'],
        ['values/styles.xml', 'values/denar_sync_styles.xml'],
      ]) {
        const target = path.join(dest, 'res', to);
        await fs.mkdir(path.dirname(target), { recursive: true });
        await fs.copyFile(path.join(source, 'res', from), target);
      }
      return mod;
    },
  ]);
};
