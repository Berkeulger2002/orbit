import assert from 'node:assert/strict';
import { before, test } from 'node:test';
import { build } from 'esbuild';

let api;

before(async () => {
  const bundle = await build({
    stdin: {
      contents: "export * from './src/api.ts';",
      resolveDir: process.cwd(),
      sourcefile: 'api-routes-test-entry.ts',
      loader: 'ts',
    },
    bundle: true,
    platform: 'node',
    format: 'esm',
    write: false,
    define: {
      'import.meta.env': JSON.stringify({
        VITE_ORBIT_API_BASE_URL: 'https://orbit.test',
        VITE_ORBIT_ADMIN_PROXY: 'false',
        DEV: false,
      }),
    },
  });
  const url = `data:text/javascript;base64,${Buffer.from(bundle.outputFiles[0].text).toString('base64')}`;
  api = await import(url);
});

function istanbulDay(offset) {
  const parts = new Intl.DateTimeFormat('en-US', {
    timeZone: 'Europe/Istanbul', year: 'numeric', month: '2-digit', day: '2-digit',
  }).formatToParts(new Date());
  const part = name => Number(parts.find(item => item.type === name).value);
  return new Date(Date.UTC(part('year'), part('month') - 1, part('day') + offset))
    .toISOString().slice(0, 10);
}

test('yesterday remains a daily puzzle across Istanbul midnight', async () => {
  assert.equal(api.isArchiveIstanbulDay('2026-12-13',
    new Date('2026-12-15T00:30:00+03:00')), true);
  assert.equal(api.isArchiveIstanbulDay('2026-12-14',
    new Date('2026-12-15T00:30:00+03:00')), false);

  const yesterday = istanbulDay(-1);
  const session = { userId: 'player', token: 'test-token', expiresAt: '' };
  const level = { date: yesterday, puzzleId: 7, revision: 1 };
  const paths = [];
  globalThis.fetch = async (url, options) => {
    paths.push(new URL(url).pathname);
    if (options.method === 'GET') return Response.json(level);
    if (new URL(url).pathname.endsWith('/result')) {
      return Response.json({ accepted: true, verified: true, movesLeft: 0 });
    }
    return new Response(null, { status: 204 });
  };

  await api.getLevelByDate(yesterday, session);
  await api.startGame(level, session);
  await api.submitResult(level, session, [], 'SOLVED', 20);
  assert.deepEqual(paths, ['/api/level', '/api/start', '/api/result']);
});

test('older puzzles still use archive endpoints', async () => {
  const old = istanbulDay(-2);
  const session = { userId: 'player', token: 'test-token', expiresAt: '' };
  const level = { date: old, puzzleId: 7, revision: 1 };
  const paths = [];
  globalThis.fetch = async (url, options) => {
    paths.push(new URL(url).pathname);
    if (options.method === 'GET') return Response.json(level);
    if (new URL(url).pathname.endsWith('/result')) {
      return Response.json({ accepted: true, verified: true, movesLeft: 0 });
    }
    return new Response(null, { status: 204 });
  };

  await api.getLevelByDate(old, session);
  await api.startGame(level, session);
  await api.submitResult(level, session, [], 'SOLVED', 20);
  assert.deepEqual(paths, ['/api/archive/level', '/api/archive/start',
    '/api/archive/result']);
});
