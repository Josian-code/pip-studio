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

/** 空间成员共用的默认账号；个人页面选择不调用此接口。 */
export function saveWorkspaceDefaultAccount(payload: {
  workspaceId: string;
  accountId: string | null;
  expectedDefaultAccountId: string | null;
}) {
  return apiPostJson<unknown>("/account/default/save", payload);
}

/** 删除与默认替换一次提交，null 明确清除被删除账号的默认。 */
export function deletePlatformAccountRecord(payload: {
  workspaceId: string;
  accountId: string;
  expectedVersion: string;
  replacementDefaultAccountId: string | null;
}) {
  return apiPostJson<unknown>("/account/record/delete", payload);
}
