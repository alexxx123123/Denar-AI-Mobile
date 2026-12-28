import CloudIcon from '@cherrystudio/app-icons/icons/cloud';
import { AvatarTrigger, Drawer } from '@cherrystudio/ui/components';
import { openDenarSync } from '@/frontend/appShell/denar/openDenarSync';
import { isDenarIntegratedPreview } from '@/shared/utils/denarBuild';
import { AccountAvatarMenu } from '@/frontend/appShell/cloud';

import { useSidebarActions } from '../context';
import { useSidebarPresence } from '../hooks/useSidebarPresence';

type SidebarProfileButtonProps = {
  disabled: boolean;
};

/** Sidebar-scoped wrapper around the shared Liquid Glass account menu. */
export function SidebarProfileButton({ disabled }: SidebarProfileButtonProps) {
  const presence = useSidebarPresence();
  const { openSettingsSubpage, prepareAccountNavigation } =
    useSidebarActions('SidebarProfileButton');

  if (isDenarIntegratedPreview) return (
    <AvatarTrigger.CapsuleButton accessibilityLabel="Google sync" disabled={disabled} onPress={() => void openDenarSync()} variant="icon" testID="denar-sidebar-sync">
      <Drawer.Glyph icon={CloudIcon} />
    </AvatarTrigger.CapsuleButton>
  );
  return (
    <AccountAvatarMenu
      active={presence !== 'closed'}
      disabled={disabled}
      onBeforeNavigate={prepareAccountNavigation}
      onOpenSettingsSubpage={openSettingsSubpage}
      preferredAlign="start"
      source="sidebar"
      subscribeTestID="sidebar-account-menu-subscribe"
      testID="sidebar-account-menu"
      triggerVariant="dock"
      usageTestID="sidebar-account-menu-usage"
    />
  );
}
