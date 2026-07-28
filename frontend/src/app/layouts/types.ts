export type ShellLayoutAccountId = number | string;

interface ShellLayoutRecord {
  [key: string]: unknown;
}

export interface ShellLayoutUser extends ShellLayoutRecord {
  avatarUrl?: string | undefined;
  email?: string | undefined;
  name?: string | undefined;
  nickname?: string | undefined;
  role?: string | undefined;
  username?: string | undefined;
}

export interface ShellLayoutAccount extends ShellLayoutRecord {
  id?: ShellLayoutAccountId | undefined;
  name?: string | undefined;
  platformKey?: string | undefined;
  platformLabel?: string | undefined;
}

export interface ShellLayoutSession extends ShellLayoutRecord {
  authenticated?: boolean | undefined;
  activePlatformAccount?: ShellLayoutAccount | null | undefined;
  activeWorkspace?: ShellLayoutRecord | null | undefined;
  activeWorkspaceId?: ShellLayoutAccountId | null | undefined;
  creditBalance?: number | string | null | undefined;
  credits?: number | string | null | undefined;
  memberRole?: string | undefined;
  membershipName?: string | undefined;
  permissions?: string[] | undefined;
  planName?: string | undefined;
  points?: number | string | null | undefined;
  platformAccounts?: ShellLayoutAccount[] | undefined;
  quotaBalance?: number | string | null | undefined;
  user?: ShellLayoutUser | null | undefined;
}

export interface ShellLayoutAlert extends ShellLayoutRecord {
  actionLabel?: string | undefined;
  desc?: string | undefined;
  id?: ShellLayoutAccountId | undefined;
  path?: string | undefined;
  tags?: string[] | undefined;
  title?: string | undefined;
  tone?: string | undefined;
}

export interface ShellHeaderAccountOption {
  label: string;
  value: ShellLayoutAccountId;
}
