import assert from 'node:assert/strict';
import { afterEach, test } from 'node:test';

import { fingerprint } from './game.ts';
import { demoLevel } from '../demo/demoLevel.ts';
import {
  claimExtraMoves,
  extraMovesClaimed,
  loadProgress,
  markTutorialSeen,
  saveProgress,
  tutorialSeen,
} from './storage.ts';

const values = new Map();
globalThis.localStorage = {
  getItem: key => values.get(key) ?? null,
  setItem: (key, value) => { values.set(key, String(value)); },
  removeItem: key => { values.delete(key); },
};
afterEach(() => values.clear());

const winningSwaps = [[3, 5], [1, 4], [0, 6]];
const repeatedSwaps = count => Array.from({ length: count }, () => [0, 1]);

function progress(swaps, outcome = null, extra = {}) {
  return {
    fingerprint: fingerprint(demoLevel),
    swaps,
    outcome,
    startedAt: 1,
    finishedAt: outcome ? 2 : null,
    synced: false,
    ...extra,
  };
}

test('a legal unfinished board resumes with its saved moves', () => {
  const saved = progress([[3, 5]]);
  saveProgress(demoLevel, saved);

  assert.deepEqual(loadProgress(demoLevel), saved);
});

test('a solved result resumes only when its swaps solve the board', () => {
  const solved = progress(winningSwaps, 'SOLVED');
  saveProgress(demoLevel, solved);
  assert.deepEqual(loadProgress(demoLevel), solved);

  saveProgress(demoLevel, progress(winningSwaps.slice(0, -1), 'SOLVED'));
  assert.equal(loadProgress(demoLevel), null);
});

test('loss and pending extra-move offer require the full normal budget', () => {
  const pending = progress(repeatedSwaps(demoLevel.budget), null,
    { offerPending: true });
  saveProgress(demoLevel, pending);
  assert.deepEqual(loadProgress(demoLevel), pending);

  const lost = progress(repeatedSwaps(demoLevel.budget), 'LOST');
  saveProgress(demoLevel, lost);
  assert.deepEqual(loadProgress(demoLevel), lost);

  saveProgress(demoLevel, progress(repeatedSwaps(demoLevel.budget - 1),
    'LOST'));
  assert.equal(loadProgress(demoLevel), null);
  saveProgress(demoLevel, progress(repeatedSwaps(demoLevel.budget - 1),
    null, { offerPending: true }));
  assert.equal(loadProgress(demoLevel), null);
});

test('extra moves resume at the budget boundary and a later solve', () => {
  const awarded = progress(repeatedSwaps(demoLevel.budget), null,
    { extraMoves: 3, offerPending: false });
  saveProgress(demoLevel, awarded);
  assert.deepEqual(loadProgress(demoLevel), awarded);

  const extraSolve = progress([...repeatedSwaps(6), ...winningSwaps],
    'SOLVED_EXTRA', { extraMoves: 3 });
  saveProgress(demoLevel, extraSolve);
  assert.deepEqual(loadProgress(demoLevel), extraSolve);

  saveProgress(demoLevel, progress(winningSwaps, 'SOLVED_EXTRA',
    { extraMoves: 3 }));
  assert.equal(loadProgress(demoLevel), null);
  saveProgress(demoLevel, progress(repeatedSwaps(demoLevel.budget - 1),
    null, { extraMoves: 3 }));
  assert.equal(loadProgress(demoLevel), null);
});

test('stale or illegal progress is rejected without clearing the extra reward', () => {
  saveProgress(demoLevel, progress([[2, 3]]));
  assert.equal(loadProgress(demoLevel), null);

  saveProgress(demoLevel, progress([], null,
    { fingerprint: 'another revision' }));
  assert.equal(loadProgress(demoLevel), null);

  claimExtraMoves(demoLevel, 'test-user');
  assert.equal(extraMovesClaimed(demoLevel, 'test-user'), true);
});

test('old replay progress is not submitted as a first run', () => {
  saveProgress(demoLevel, progress([[3, 5]], null, { retryNumber: 1 }));
  assert.equal(loadProgress(demoLevel), null);
});

test('the guided lesson is shown only until it is finished or skipped', () => {
  assert.equal(tutorialSeen(), false);
  markTutorialSeen();
  assert.equal(tutorialSeen(), true);
});
