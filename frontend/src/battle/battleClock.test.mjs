import assert from 'node:assert/strict';
import test from 'node:test';
import { remainingBattleSeconds } from './battleClock.ts';

test('Battle countdown follows server time even when the device clock differs', () => {
  assert.equal(remainingBattleSeconds('2030-01-01T00:00:10Z',
    '2030-01-01T00:00:00Z', 90_000, 95_000), 5);
  assert.equal(remainingBattleSeconds('2030-01-01T00:00:10Z',
    '2030-01-01T00:00:00Z', 9_000_000, 9_012_000), 0);
});

test('Battle countdown is zero without an active deadline', () => {
  assert.equal(remainingBattleSeconds(null,
    '2030-01-01T00:00:00Z', 0, 0), 0);
});
