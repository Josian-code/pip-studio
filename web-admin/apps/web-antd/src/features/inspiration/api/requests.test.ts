import { afterEach, describe, expect, it, vi } from 'vitest';

import {
  getAdminExecutionTask,
  saveAdminConfig,
  submitAdminChannelTask,
} from './requests';

const { post, get } = vi.hoisted(() => ({ post: vi.fn(), get: vi.fn() }));
vi.mock('#/api/request', () => ({ requestClient: { post, get } }));
afterEach(() => vi.clearAllMocks());

describe('channel task submission', () => {
  it('uses the shared authorized task endpoint and preserves its error for the admin result drawer', async () => {
    get.mockRejectedValueOnce({ message: '任务不存在或无权访问' });
    await expect(getAdminExecutionTask('42')).rejects.toThrow(
      '任务不存在或无权访问',
    );
    expect(get).toHaveBeenCalledWith('/execution/job/detail', {
      params: { jobId: '42' },
    });
  });
  it.each([
    { code: 14012, message: '配置已被其他管理员修改' },
    { response: { data: { code: 14012, message: '配置已被其他管理员修改' } } },
  ])(
    'preserves policy conflicts from Vben response bodies and objects',
    async (cause) => {
      post.mockRejectedValueOnce(cause);
      await expect(
        saveAdminConfig({
          configType: 'heat',
          expectedProfileId: '1234567890123456789',
          values: {},
        }),
      ).rejects.toMatchObject({ message: '配置已被其他管理员修改', cause });
    },
  );

  it.each([
    'collect',
    'validate',
    'validate_enable',
    'recover',
    'verify_recovery',
  ] as const)(
    'preserves the backend rejection reason for %s',
    async (action) => {
      const cause = {
        response: { data: { code: 10003, message: '权限拒绝' } },
      };
      post.mockRejectedValueOnce(cause);
      await expect(
        submitAdminChannelTask({
          channelId: 10,
          action,
          idempotencyKey: 'test',
        }),
      ).rejects.toMatchObject({ message: '权限拒绝', cause });
    },
  );

  it('preserves network errors and successful task references', async () => {
    const payload = {
      channelId: 10,
      action: 'collect' as const,
      idempotencyKey: 'test',
    };
    post.mockRejectedValueOnce(new Error('连接超时'));
    await expect(submitAdminChannelTask(payload)).rejects.toThrow('连接超时');
    post.mockResolvedValueOnce({ accepted: true, jobId: 20 });
    await expect(submitAdminChannelTask(payload)).resolves.toEqual({
      accepted: true,
      jobId: 20,
    });
  });
});
