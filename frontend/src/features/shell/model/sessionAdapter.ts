import { switchActivePlatformAccount } from "@/features/account/api";
import { dismissDashboardAlert, getDashboardAlerts } from "@/features/operation/dashboard/api";
import { getSession } from "@/features/user";

type PlatformAccountId = number | string;

/**
 * 读取壳层会话上下文。业务事实仍归 user / workspace / account，shell 只消费摘要。
 */
export function fetchShellSession() {
  return getSession();
}

/**
 * 读取壳层提醒入口数据。提醒事实归 operation，shell 只负责展示入口。
 */
export function fetchShellDashboardAlerts() {
  return getDashboardAlerts();
}

/**
 * 忽略壳层提醒。操作落回 operation 的公开能力。
 */
export function dismissShellDashboardAlert(alertId: PlatformAccountId) {
  return dismissDashboardAlert(alertId);
}

/**
 * 切换壳层当前平台账号。账号上下文归 account，shell 只触发公开动作。
 */
export function switchShellActiveAccount(accountId: PlatformAccountId, workspaceId: PlatformAccountId | null) {
  return switchActivePlatformAccount({ platformAccountId: accountId, workspaceId });
}
