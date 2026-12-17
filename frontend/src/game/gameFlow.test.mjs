import assert from 'node:assert/strict';
import { before, test } from 'node:test';
import { build } from 'esbuild';

const values = new Map();
globalThis.localStorage = {
  getItem: key => values.get(key) ?? null,
  setItem: (key, value) => { values.set(key, String(value)); },
  removeItem: key => { values.delete(key); },
};

let withSession;
let ApiError;
let saveSession;
let loadSession;
let completedWordWaveFromStates;

before(async () => {
  const bundle = await build({
    stdin: {
      contents: [
        "export { withSession } from './src/game/gameFlow.ts';",
        "export { ApiError } from './src/api.ts';",
        "export { saveSession, loadSession } from './src/game/storage.ts';",
        "export { completedWordWaveFromStates } from './src/game/gameFlow.ts';",
      ].join('\n'),
      resolveDir: process.cwd(),
      sourcefile: 'session-recovery-test-entry.ts',
      loader: 'ts',
    },
    bundle: true,
    platform: 'node',
    format: 'esm',
    write: false,
    define: {
      'import.meta.env': JSON.stringify({
        VITE_ORBIT_API_BASE_URL: 'http://localhost:8080',
        VITE_ORBIT_HOST_ORIGIN: '',
        VITE_ORBIT_ADMIN_PROXY: 'false',
        DEV: false,
      }),
    },
  });
  const url = `data:text/javascript;base64,${Buffer.from(bundle.outputFiles[0].text).toString('base64')}`;
  ({ withSession, ApiError, saveSession, loadSession,
    completedWordWaveFromStates } = await import(url));
});

test('Battle waves only across words newly completed by a board update', () => {
  const words = [
    { id: 0, dir: 'H', cells: [0, 1, 2] },
    { id: 1, dir: 'V', cells: [2, 3] },
  ];
  const before = ['IN_PLACE', 'IN_WORD', 'IN_PLACE', 'ELSEWHERE'];
  const after = ['IN_PLACE', 'IN_PLACE', 'IN_PLACE', 'ELSEWHERE'];
  assert.deepEqual(completedWordWaveFromStates(words, before, after),
    { 0: 0, 1: 85, 2: 170 });
  assert.equal(completedWordWaveFromStates(words, after, after), null);
});

test('a rejected guest token is replaced and the operation runs once more', async () => {
  values.clear();
  const expiresAt = new Date(Date.now() + 60_000).toISOString();
  const oldSession = { userId: 'old', token: 'old-token', expiresAt };
  const newSession = { userId: 'new', token: 'new-token', expiresAt };
  saveSession(oldSession);

  let guestRequests = 0;
  globalThis.fetch = async () => {
    guestRequests++;
    return new Response(JSON.stringify(newSession), {
      status: 201,
      headers: { 'Content-Type': 'application/json' },
    });
  };

  const seen = [];
  const result = await withSession(async session => {
    seen.push(session.userId);
    if (session.userId === 'old') throw new ApiError('expired', 401);
    return 'started';
  });

  assert.deepEqual(seen, ['old', 'new']);
  assert.equal(guestRequests, 1);
  assert.equal(result.value, 'started');
  assert.deepEqual(result.session, newSession);
  assert.deepEqual(loadSession(), newSession);
});

test('another authorization error keeps the current session', async () => {
  values.clear();
  const oldSession = {
    userId: 'old', token: 'old-token',
    expiresAt: new Date(Date.now() + 60_000).toISOString(),
  };
  saveSession(oldSession);
  globalThis.fetch = async () => { throw Error('guest endpoint should not be called'); };

  await assert.rejects(
      withSession(async () => { throw new ApiError('forbidden', 403); }),
      error => error instanceof ApiError && error.status === 403
  );
  assert.deepEqual(loadSession(), oldSession);
});
