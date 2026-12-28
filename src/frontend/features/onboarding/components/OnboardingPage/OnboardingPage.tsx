import { Image } from 'react-native';
import { isDenarIntegratedPreview } from '@/shared/utils/denarBuild';
import { FirstUse, type FirstUseProps } from '@cherrystudio/ui/components';
import { useTranslation } from 'react-i18next';

import { useFocusedBackPress } from '@/frontend/appShell/navigation';
import { useStartupCoverVisible } from '@/frontend/appShell/startup';

type OnboardingPageProps = Omit<FirstUseProps, 'back' | 'brandName' | 'startupCoverVisible'> & {
  onBack?: () => void;
};

export function OnboardingPage({ onBack, ...props }: OnboardingPageProps) {
  const { t } = useTranslation();
  const startupCoverVisible = useStartupCoverVisible();
  useFocusedBackPress(onBack ?? (() => {}), Boolean(onBack));
  return (
    <FirstUse
      {...props}
      brandName={isDenarIntegratedPreview ? 'Denar AI' : 'Cherry Studio'}
      brandMark={isDenarIntegratedPreview ? (size) => (
        <Image source={require('@/assets/denar-mobile.png')} style={{ width: size, height: size, borderRadius: size / 5 }} />
      ) : undefined}
      startupCoverVisible={startupCoverVisible}
      back={
        onBack ? { label: t('common.back'), onPress: onBack, testID: 'onboarding-back' } : undefined
      }
    />
  );
}
