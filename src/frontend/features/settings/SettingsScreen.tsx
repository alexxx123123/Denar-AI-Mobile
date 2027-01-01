import ActivityIcon from '@cherrystudio/app-icons/icons/activity';
import BellIcon from '@cherrystudio/app-icons/icons/bell';
import CloudIcon from '@cherrystudio/app-icons/icons/cloud';
import DatabaseIcon from '@cherrystudio/app-icons/icons/database';
import InfoIcon from '@cherrystudio/app-icons/icons/info';
import LockIcon from '@cherrystudio/app-icons/icons/lock';
import MicIcon from '@cherrystudio/app-icons/icons/mic';
import PackageIcon from '@cherrystudio/app-icons/icons/package';
import Settings2Icon from '@cherrystudio/app-icons/icons/settings-2';
import ShieldIcon from '@cherrystudio/app-icons/icons/shield';
import Trash2Icon from '@cherrystudio/app-icons/icons/trash-2';
import { Section, Typography, Glyph } from '@cherrystudio/ui/components';
import { ContentStack, avatarMetrics } from '@cherrystudio/ui/layout';
import { useRouter } from 'expo-router';
import { useCallback } from 'react';
import { Platform } from 'react-native';

import { ProfileAvatarImage } from '@/frontend/components/Avatar';
import { CapabilityLabel } from '@/frontend/components/Policy';
import { usePreference } from '@/frontend/data/hooks';
import { useI18n } from '@/frontend/i18n';

import { SettingsScrollPage } from './components/SettingsScrollPage';
import { useProviderListNavigation } from './provider';

export default function SettingsScreen() {
  const { t } = useI18n();
  const router = useRouter();
  const [userName] = usePreference('app.user.name');
  const displayName = userName.trim() || t('settings.profile.setPrompt');
  const profileLabel = (
    <Typography.Body emphasis="strong" numberOfLines={1}>
      {displayName}
    </Typography.Body>
  );
  const avatar = (
    <ProfileAvatarImage accessibilityLabel={displayName} size={avatarMetrics.account.image} />
  );
  const { openProviderList, prepareProviderList } = useProviderListNavigation();

  const openProfileSettings = useCallback(() => {
    router.push('/settings/profile');
  }, [router]);
  return (
    <ContentStack size="fill">
      <SettingsScrollPage layout="overview" headerProps={{}}>
        <Section>
          <Section.Item
            accessibilityHint={t('settings.profile.edit')}
            label={profileLabel}
            leading={avatar}
            onPress={openProfileSettings}
            showChevron
          />
        </Section>
        <Section>
          <Section.Item
            accessibilityLabel={t('settings.items.modelService')}
            label={
              <CapabilityLabel
                capability="providerSettings"
                label={t('settings.items.modelService')}
              />
            }
            leading={<Glyph icon={CloudIcon} />}
            onPress={openProviderList}
            onPressIn={prepareProviderList}
          />
          <Section.Item
            accessibilityLabel={t('settings.items.defaultModel')}
            label={
              <CapabilityLabel
                capability="modelSettings"
                label={t('settings.items.defaultModel')}
              />
            }
            leading={<Glyph icon={PackageIcon} />}
            onPress={() => router.push('/settings/model')}
          />
          <Section.Item
            label="Connect to Denar Desktop"
            leading={<Glyph icon={CloudIcon} />}
            onPress={() => router.push('/settings/device-connections')}
            testID="denar-desktop-connections"
          />
          <Section.Item
            label={t('aiUsage.title')}
            leading={<Glyph icon={ActivityIcon} />}
            onPress={() => router.push('/home/ai-usage')}
            testID="settings-ai-usage"
          />
        </Section>
        <Section>
          <Section.Item
            label={t('settings.general.title')}
            leading={<Glyph icon={Settings2Icon} />}
            onPress={() => router.push('/settings/appearance')}
            testID="settings-general"
          />
          <Section.Item
            label={t('settings.voice.title')}
            leading={<Glyph icon={MicIcon} />}
            onPress={() => router.push('/settings/voice')}
            testID="settings-voice"
          />
          {Platform.OS === 'ios' || Platform.OS === 'android' ? (
            <Section.Item
              label={t('settings.items.notifications')}
              leading={<Glyph icon={BellIcon} />}
              onPress={() => router.push('/settings/notifications')}
            />
          ) : null}
          <Section.Item
            label={t('settings.items.permissions')}
            leading={<Glyph icon={LockIcon} />}
            onPress={() => router.push('/settings/permissions')}
          />
        </Section>
        <Section>
          <Section.Item
            label={t('settings.data.title')}
            leading={<Glyph icon={DatabaseIcon} />}
            onPress={() => router.push('/settings/data')}
            testID="settings-data"
          />
          <Section.Item
            label={t('trash.settingsTitle')}
            leading={<Glyph icon={Trash2Icon} />}
            onPress={() => router.push('/settings/trash')}
            testID="settings-trash"
          />
          <Section.Item
            label={t('settings.privacy.title')}
            leading={<Glyph icon={ShieldIcon} />}
            onPress={() => router.push('/settings/privacy')}
          />
          <Section.Item
            label={t('settings.items.aboutUs')}
            leading={<Glyph icon={InfoIcon} />}
            onPress={() => router.push('/settings/about')}
          />
        </Section>
      </SettingsScrollPage>
    </ContentStack>
  );
}
