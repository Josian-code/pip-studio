import { requestClient } from '#/api/request';

/** 真实发布事实的聚合；草稿、受理、审核、公开互斥，投递次数单独计数。 */
export interface PublishStatistics {
  packageCount: number;
  attemptCount: number;
  draftSavedCount: number;
  acceptedCount: number;
  underReviewCount: number;
  publicCount: number;
  failedCount: number;
  unknownCount: number;
  lastAttemptTime: null | string;
}

/** 由已读取账号详情提供明确目标，不读取管理员的默认 Workspace。 */
export interface PublishAccountAdminTarget {
  workspaceId: string;
  accountId: string;
}

/** 包和尝试共用的脱敏事实投影；不包含正文、原始载荷或外部地址。 */
export interface PublishAccountRecord extends PublishAccountAdminTarget {
  publishPackageId: string;
  packageVersionId: null | string;
  contentItemId: null | string;
  planId: null | string;
  planTargetId: null | string;
  attemptId: null | string;
  receiptId: null | string;
  providerReceiptId: null | string;
  platformKey: string;
  sceneKey: null | string;
  contentType: string;
  creationMode?: null | string;
  creationMethod?: null | string;
  title: null | string;
  packageStatus: null | string;
  attemptStatus: null | string;
  actionType: null | string;
  deliveryStatus: string;
  receiptType: null | string;
  receiptStatus: null | string;
  providerStatus: null | string;
  failureCategory: null | string;
  errorCode: null | string;
  externalRefPresent: boolean;
  createdTime: null | string;
  startedTime: null | string;
  finishedTime: null | string;
  receivedTime: null | string;
}

export type PublishAccountAdminPageQuery = PublishAccountAdminTarget & { page: number; size: number };
export interface PublishAccountAdminPage {
  records: PublishAccountRecord[];
  totalCount: number;
}

/** 每个发布包一条记录，附最近投递与正式平台回执，不发起平台查询。 */
export function listAdminAccountPublishRecords(
  query: PublishAccountAdminPageQuery,
  signal?: AbortSignal,
) {
  return requestClient.get<PublishAccountAdminPage>(
    '/account/admin/platformAccount/publishRecordPage', { params: query, signal });
}

/** 每个真实投递尝试一条记录，历史失败保留为事实，不执行发送或重试。 */
export function listAdminAccountPublishAttempts(
  query: PublishAccountAdminPageQuery,
  signal?: AbortSignal,
) {
  return requestClient.get<PublishAccountAdminPage>(
    '/account/admin/platformAccount/publishAttemptPage', { params: query, signal });
}
