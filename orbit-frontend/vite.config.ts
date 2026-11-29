import { defineConfig, loadEnv } from 'vite';

export default defineConfig(({ command, mode }) => {
  const env = loadEnv(mode, process.cwd(), '');
  const localAdminProxy = command === 'serve'
    && env.VITE_ORBIT_ADMIN_PROXY === 'true';

  if (localAdminProxy) {
    const backend = new URL(env.VITE_ORBIT_API_BASE_URL || '');
    if (!['localhost', '127.0.0.1', '[::1]'].includes(backend.hostname)) {
      throw new Error('Admin proxy yalnızca localhost backend ile kullanılabilir.');
    }
    if (!env.ORBIT_ADMIN_TOKEN?.trim()) {
      throw new Error('ORBIT_ADMIN_TOKEN gerekli.');
    }
  }

  return {
    server: {
      host: localAdminProxy ? '127.0.0.1' : '0.0.0.0',
      proxy: localAdminProxy ? {
        '/api/admin': {
          target: env.VITE_ORBIT_API_BASE_URL,
          changeOrigin: true,
          configure(proxy) {
            proxy.on('proxyReq', request => {
              request.setHeader('X-Orbit-Admin-Token', env.ORBIT_ADMIN_TOKEN);
            });
          },
        },
      } : undefined,
    },
  };
});
