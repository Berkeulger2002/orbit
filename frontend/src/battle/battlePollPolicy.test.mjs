import assert from 'node:assert/strict';
import test from 'node:test';
import { battlePollDelay } from './battlePollPolicy.ts';

test('a connected match has a short safety check for the 15-second turn', () => {
  assert.equal(battlePollDelay('ACTIVE', true), 5000);
  assert.equal(battlePollDelay('WAITING', true), 5000);
});

test('idle sockets are checked rarely while a disconnected socket keeps the old fallback', () => {
  assert.equal(battlePollDelay(null, true), 60000);
  assert.equal(battlePollDelay('FINISHED', true), 60000);
  assert.equal(battlePollDelay('ACTIVE', false), 3000);
  assert.equal(battlePollDelay(null, false), 3000);
});
