import Constants from 'expo-constants';

/** Only the explicitly selected Denar Android build uses these overrides. */
export const isDenarIntegratedPreview = Constants.expoConfig?.extra?.denarIntegratedPreview === true;
