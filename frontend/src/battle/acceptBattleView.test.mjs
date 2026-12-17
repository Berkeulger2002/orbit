import assert from 'node:assert/strict';
import test from 'node:test';
import { acceptBattleView } from './acceptBattleView.ts';

test('an older waiting room can replace a newer cancelled search when it starts', () => {
  const cancelled = { matchId: 'own-search', status: 'CANCELLED', version: 1,
    createdAt: '2026-12-15T12:00:00Z' };
  const joined = { matchId: 'older-room', status: 'ACTIVE', version: 2,
    createdAt: '2026-12-15T11:59:00Z' };
  assert.equal(acceptBattleView(cancelled, joined), joined);
});

test('late waiting responses cannot replace an active match', () => {
  const joined = { matchId: 'older-room', status: 'ACTIVE', version: 2 };
  const oldWaiting = { matchId: 'own-search', status: 'WAITING', version: 0 };
  assert.equal(acceptBattleView(joined, oldWaiting), joined);
  const finished = { ...joined, status: 'FINISHED', version: 3 };
  assert.equal(acceptBattleView(joined, finished), finished);
  assert.equal(acceptBattleView(finished,
    { matchId: 'next-search', status: 'WAITING', version: 0 }).matchId,
  'next-search');
  assert.equal(acceptBattleView(finished, joined), finished);
});
