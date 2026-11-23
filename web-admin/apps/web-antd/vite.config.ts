import { defineConfig } from '@vben/vite-config';
import { loadEnv } from 'vite';

export default defineConfig(async ({ command, mode }) => {
  const config = {
    application: {
      archiver: false,
      nitroMock: false,
    },
  };
  if (command !== 'serve') return config;

  const env = loadEnv(mode, process.cwd(), '');
  const backendTarget = env.VITE_DEV_BACKEND_TARGET?.trim();
  const frontendTarget = env.VITE_DEV_FRONTEND_TARGET?.trim();
  if (!backendTarget || !frontendTarget) {
    throw new Error(
      '请在 web-admin/apps/web-antd/.env.local 配置 VITE_DEV_BACKEND_TARGET 和 VITE_DEV_FRONTEND_TARGET。',
    );
  }

  return {
    ...config,
    vite: {
      server: {
        proxy: {
          '^/pip/(?:user|admin/(?:inspiration|permissions|permissionChange)|account|publish|execution|material|ai)(?:/|$)':
            {
              changeOrigin: true,
              target: backendTarget,
              ws: true,
            },
          '^/pip/assets/images(?:/|$)': {
            changeOrigin: true,
            target: frontendTarget,
          },
        },
      },
    },
  };
});
