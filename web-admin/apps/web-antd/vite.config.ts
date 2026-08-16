import { defineConfig } from '@vben/vite-config';

export default defineConfig(async () => {
  return {
    application: {
      archiver: false,
      nitroMock: false,
    },
    vite: {
      server: {
        proxy: {
          '^/pip/(?:user|admin/inspiration|execution)(?:/|$)': {
            changeOrigin: true,
            target: 'http://127.0.0.1:8088',
            ws: true,
          },
        },
      },
    },
  };
});
