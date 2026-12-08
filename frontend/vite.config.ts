import { defineConfig, loadEnv } from 'vite';
import { execFile } from 'node:child_process';
import { mkdtemp, readFile, readdir, rm } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { join, resolve } from 'node:path';
import { promisify } from 'node:util';

const execFileAsync = promisify(execFile);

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
    plugins: localAdminProxy ? [{
      name: 'orbit-local-candidate-generator',
      configureServer(server) {
        server.middlewares.use('/__orbit-local/generate', async (request, response) => {
          if (request.method !== 'POST') {
            response.writeHead(405).end();
            return;
          }
          const params = new URL(request.url || '/', 'http://localhost').searchParams;
          const day = params.get('date');
          const variation = params.get('variation');
          const excludedShapes = params.get('excludeShapes');
          if (!day || !/^\d{4}-\d{2}-\d{2}$/.test(day)) {
            response.writeHead(400, { 'Content-Type': 'application/json' })
              .end(JSON.stringify({ message: 'Geçerli bir yayın tarihi seç.' }));
            return;
          }
          if (variation && !/^[0-9a-f-]{36}$/.test(variation)) {
            response.writeHead(400, { 'Content-Type': 'application/json' })
              .end(JSON.stringify({ message: 'Geçersiz aday varyasyonu.' }));
            return;
          }
          if (excludedShapes && excludedShapes.length > 2000) {
            response.writeHead(400, { 'Content-Type': 'application/json' })
              .end(JSON.stringify({ message: 'Önceki şekil listesi çok uzun.' }));
            return;
          }
          const output = await mkdtemp(join(tmpdir(), 'orbit-candidates-'));
          try {
            await execFileAsync('python3', [
              'generator/cli.py', 'generate', '--from', day, '--days', '1', '--output', output,
              ...(variation ? ['--variation', variation] : []),
              ...(excludedShapes ? ['--exclude-shapes', excludedShapes] : []),
            ], { cwd: resolve(process.cwd(), '..'), timeout: 120_000, maxBuffer: 1024 * 1024 });
            const files = (await readdir(output)).filter(file => file.endsWith('.json')).sort();
            const candidates = await Promise.all(files.map(async file =>
              JSON.parse(await readFile(join(output, file), 'utf8'))));
            response.writeHead(200, { 'Content-Type': 'application/json', 'Cache-Control': 'no-store' })
              .end(JSON.stringify(candidates));
          } catch (error) {
            const message = error instanceof Error ? error.message : 'Aday üretilemedi.';
            response.writeHead(500, { 'Content-Type': 'application/json' })
              .end(JSON.stringify({ message }));
          } finally {
            await rm(output, { recursive: true, force: true });
          }
        });
      },
    }] : [],
    server: {
      host: localAdminProxy ? '127.0.0.1' : '0.0.0.0',
      proxy: localAdminProxy ? {
        '/api/admin': {
          target: env.VITE_ORBIT_API_BASE_URL,
          changeOrigin: true,
          configure(proxy) {
            proxy.on('proxyReq', request => {
              request.setHeader('X-Orbit-Admin-Token', env.ORBIT_ADMIN_TOKEN);
              // Tarayıcı Vite ile aynı origin'de; backend bu yerel adresi
              // ayrı bir CORS isteği olarak değerlendirmemeli.
              request.removeHeader('origin');
            });
          },
        },
        '/api': {
          target: env.VITE_ORBIT_API_BASE_URL,
          changeOrigin: true,
          configure(proxy) {
            proxy.on('proxyReq', request => {
              request.removeHeader('origin');
            });
          },
        },
      } : undefined,
    },
  };
});
