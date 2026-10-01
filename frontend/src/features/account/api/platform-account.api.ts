import { apiPostJson } from "@/shared/api/request";

type PlatformAccountId = string | number;

export interface PlatformAccountSwitchPayload {
  platformAccountId: PlatformAccountId;
  workspaceId?: PlatformAccountId | null | undefined;
}

export interface PlatformAccountSwitchResult {
  activePlatformAccountId?: PlatformAccountId | null | undefined;
  activePlatformKey?: string | undefined;
  ok?: boolean | undefined;
}

/**
 * 切换当前 Workspace 下的当前平台账号。
 *
 * @param payload 平台账号切换请求
 * @returns 切换后的当前平台账号
 */
export function switchActivePlatformAccount(payload: PlatformAccountSwitchPayload) {
  return apiPostJson<PlatformAccountSwitchResult>("/account/switchActive", payload);
}
