import { startActivityAsync } from 'expo-intent-launcher';
import { Alert, Platform } from 'react-native';

import { isDenarIntegratedPreview } from '@/shared/utils/denarBuild';

let opening = false;

/** Native sync keeps its account tokens, passphrase and key material outside JS. */
export async function openDenarSync(): Promise<void> {
  if (!isDenarIntegratedPreview || Platform.OS !== 'android' || opening) return;
  opening = true;
  try {
    await startActivityAsync('ai.denar.mobile.OPEN_SYNC', {
      packageName: 'ai.denar.mobile',
      className: 'ai.denar.mobile.DenarSyncActivity',
    });
  } catch {
    Alert.alert('Denar AI', 'Could not open encrypted sync. Please try again.');
  } finally {
    opening = false;
  }
}
