import type { AdminChannel } from '../api';

export function channelRepairAction(channel: AdminChannel) {
  if (channel.configStatus !== 'ready' || channel.credentialStatus === 'missing')
    return 'validate';
  const recoverable = channel.complianceStatus === 'allowed' &&
    (channel.lifecycleStatus === 'active' ||
      (channel.lifecycleStatus === 'restricted' && channel.manualRequired));
  if (recoverable && channel.recoveryStatus === 'pending_it') return 'verify_recovery';
  if (recoverable && channel.manualRequired && channel.recoveryStatus !== 'repairing') return 'recover';
  if (channel.lifecycleStatus !== 'active' || channel.complianceStatus !== 'allowed') return 'validate_enable';
  return 'check';
}
