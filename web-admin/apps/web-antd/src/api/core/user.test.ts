import { beforeEach, describe, expect, it, vi } from 'vitest';

const requestGet = vi.hoisted(() => vi.fn());
const requestPost = vi.hoisted(() => vi.fn());

vi.mock('#/api/request', () => ({
  requestClient: {
    get: requestGet,
    post: requestPost,
  },
}));

vi.mock('#/lib/pip-auth-token', () => ({
  readPipAuthToken: () => ({ tokenValue: 'admin-token' }),
}));

import {
  getUserInfoApi,
  updateUserAccountProfileApi,
  updateUserPasswordApi,
} from './user';

describe('admin user api', () => {
  beforeEach(() => {
    requestGet.mockReset();
    requestPost.mockReset();
  });

  it('maps the real session user to the Vben shell user', async () => {
    requestGet.mockResolvedValue({
      authenticated: true,
      user: {
        avatarUrl: '/avatar.png',
        email: 'admin@example.com',
        id: 7,
        intro: '后台管理员',
        name: 'admin',
        nickname: '管理员',
        phone: '13800000000',
        role: 'admin',
      },
    });

    await expect(getUserInfoApi()).resolves.toMatchObject({
      avatar: '/avatar.png',
      desc: 'admin@example.com',
      realName: '管理员',
      roles: ['admin'],
      userId: '7',
      username: 'admin',
    });
    expect(requestGet).toHaveBeenCalledWith('/user/session');
  });

  it('sends only editable account fields', async () => {
    requestPost.mockResolvedValue({ ok: true, message: '账户资料已更新' });

    await updateUserAccountProfileApi({
      email: 'admin@example.com',
      intro: '后台管理员',
      nickname: '管理员',
      phone: '13800000000',
    });

    expect(requestPost).toHaveBeenCalledWith('/user/account/profile', {
      email: 'admin@example.com',
      intro: '后台管理员',
      nickname: '管理员',
      phone: '13800000000',
    });
  });

  it('hashes the password and excludes presentation-only fields', async () => {
    requestPost.mockResolvedValue({ ok: true, userId: 7 });

    await updateUserPasswordApi('Password1!');

    expect(requestPost).toHaveBeenCalledWith('/user/profile', {
      password: '0cef1fb10f60529028a71f58e54ed07b',
    });
  });
});
