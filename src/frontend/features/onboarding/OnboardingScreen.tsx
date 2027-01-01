import { FirstUse, useToast } from '@cherrystudio/ui/components';
import { Redirect, useRouter } from 'expo-router';
import { useRef, useState } from 'react';

import { useAccount } from '@/frontend/appShell/account';
import { usePrivacyConsent } from '@/frontend/appShell/privacy';
import { useI18n } from '@/frontend/i18n';

import { OnboardingPage } from './components/OnboardingPage';
import { useOnboardingProgress } from './setup/useOnboardingProgress';

/** Denar uses your own providers. Onboarding requires neither an upstream account nor payment. */
export function OnboardingScreen() {
  const { t } = useI18n();
  const { toast } = useToast();
  const router = useRouter();
  const progress = useOnboardingProgress();
  const privacy = usePrivacyConsent();
  const { account } = useAccount();
  const active = useRef(false);
  const [pending, setPending] = useState<'provider' | 'skip' | null>(null);
  const disabled = pending !== null || progress.isSaving || privacy.isSaving;

  if (progress.status === 'completed' || progress.status === 'skipped') {
    return <Redirect href="/" />;
  }

  const start = async (action: 'provider' | 'skip') => {
    if (active.current || disabled) return;
    active.current = true;
    setPending(action);
    try {
      if (privacy.isPending && !(await privacy.decline())) {
        toast.show({ label: t('privacyConsent.saveFailed'), variant: 'danger' });
        return;
      }
      account.dismissPrompt();
      if (action === 'provider') {
        if (await progress.advance('pending')) router.replace('/onboarding/provider');
      } else {
        await progress.skip();
      }
    } finally {
      active.current = false;
      setPending(null);
    }
  };

  return (
    <OnboardingPage
      title="Denar AI"
      description={t('onboarding.intro.description')}
      testID="onboarding-account"
      variant="welcome"
      footer={
        <>
          <FirstUse.Button
            disabled={disabled}
            loading={pending === 'provider'}
            onPress={() => void start('provider')}
            testID="onboarding-use-own-provider"
          >
            {t('onboarding.account.useOwnProvider')}
          </FirstUse.Button>
          <FirstUse.Button
            disabled={disabled}
            loading={pending === 'skip'}
            onPress={() => void start('skip')}
            testID="onboarding-skip"
            variant="secondary"
          >
            {t('onboarding.skipSetup')}
          </FirstUse.Button>
        </>
      }
    />
  );
}
