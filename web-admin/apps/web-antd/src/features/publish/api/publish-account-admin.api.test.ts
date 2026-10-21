import { beforeEach, describe, expect, it, vi } from 'vitest';

import { listAdminAccountPublishAttempts, listAdminAccountPublishRecords } from './publish-account-admin.api';

const request = vi.hoisted(() => ({ get: vi.fn() }));
vi.mock('#/api/request', () => ({ requestClient: request }));

describe('account publish history read contract', () => {
  beforeEach(() => vi.clearAllMocks());

  it.each([
    [listAdminAccountPublishRecords, '/account/admin/platformAccount/publishRecordPage'],
    [listAdminAccountPublishAttempts, '/account/admin/platformAccount/publishAttemptPage'],
  ] as const)('keeps explicit IDs and physical pagination for %s', async (read, endpoint) => {
    const query = { workspaceId: '9007199254740993', accountId: '9007199254740994', page: 4, size: 20 };
    const controller = new AbortController();
    await read(query, controller.signal);
    expect(request.get).toHaveBeenCalledWith(endpoint, { params: query, signal: controller.signal });
  });
});
