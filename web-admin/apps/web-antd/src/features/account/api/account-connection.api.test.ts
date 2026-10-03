import { beforeEach, describe, expect, it, vi } from 'vitest';
import {
  cancelBootstrapCommand,
  executeBootstrapConnection,
  executeBootstrapCredential,
  getBootstrapJob,
} from './account-connection.api';

const request = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn() }));
vi.mock('#/api/request', () => ({ requestClient: request }));

describe('bootstrap original action contracts', () => {
  beforeEach(() => vi.clearAllMocks());

  it('sends Secret only to the credential write, not to connection execution', async () => {
    request.post.mockResolvedValue({
      accountId: '2',
      workspaceId: '1',
      canReadEncrypted: true,
    });
    await executeBootstrapCredential('1', '3', 'transient');
    await executeBootstrapConnection('1', '4');
    expect(request.post.mock.calls).toEqual([
      [
        '/account/credential/execute',
        { workspaceId: '1', commandId: '3', secret: 'transient' },
      ],
      ['/account/connection/execute', { workspaceId: '1', commandId: '4' }],
    ]);
  });

  it('queries the original job and rejects only through the existing command cancellation protocol', async () => {
    await getBootstrapJob('1', '5');
    await cancelBootstrapCommand('1', '3');
    expect(request.get).toHaveBeenCalledWith('/execution/job/fact/detail', {
      params: { workspaceId: '1', jobId: '5' },
    });
    expect(request.post).toHaveBeenCalledWith('/execution/command/cancel', {
      workspaceId: '1',
      commandId: '3',
      decision: 'rejected',
      decisionJson: '{}',
    });
  });
});
