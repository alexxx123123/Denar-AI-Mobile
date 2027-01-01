import GithubIcon from '@cherrystudio/app-icons/icons/github';
import { Section, Typography, Glyph, BrandAvatar } from '@cherrystudio/ui/components';
import { ContentStack } from '@cherrystudio/ui/layout';
import * as Application from 'expo-application';

import { getAppLogo } from '@/frontend/appShell/branding';
import { useI18n } from '@/frontend/i18n';
import { openExternalUrl } from '@/frontend/utils/openExternalUrl';

import { SettingsScrollPage } from '../components/SettingsScrollPage';

export default function AboutSettingsScreen() {
  const { t } = useI18n();
  return (
    <SettingsScrollPage gap="group" headerProps={{ title: t('settings.about.header') }}>
      <BrandAvatar.Signature source={getAppLogo()}>
        <ContentStack align="center" gap="tight">
          <Typography.SubsectionTitle>Denar AI</Typography.SubsectionTitle>
          <Typography.Description align="center">
            {Application.nativeApplicationVersion ?? '0.1.0'} · Android preview
          </Typography.Description>
          <Typography.Description align="center">
            Independent AGPL-3.0 fork of Cherry Studio App
          </Typography.Description>
        </ContentStack>
      </BrandAvatar.Signature>
      <Section>
        <Section.Item
          label="Denar Mobile source and updates"
          leading={<Glyph icon={GithubIcon} />}
          onPress={() => void openExternalUrl('https://github.com/alexxx123123/Denar-AI-Mobile')}
        />
        <Section.Item
          label="Denar Desktop"
          leading={<Glyph icon={GithubIcon} />}
          onPress={() => void openExternalUrl('https://github.com/alexxx123123/Denar-AI-Desktop')}
        />
        <Section.Item
          label="Upstream source and license"
          leading={<Glyph icon={GithubIcon} />}
          onPress={() => void openExternalUrl('https://github.com/CherryHQ/cherry-studio-app')}
        />
      </Section>
    </SettingsScrollPage>
  );
}
