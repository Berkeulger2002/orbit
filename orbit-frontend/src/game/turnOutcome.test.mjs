import assert from 'node:assert/strict';
import test from 'node:test';

import { turnOutcome } from './turnOutcome.ts';

const budget = 8;

test('solving within the normal budget is a regular win', () => {
  assert.deepEqual(turnOutcome(true, 3, budget, 0, false), {
    outcome: 'SOLVED', offerPending: false,
  });
});

test('unsolved play continues until the normal budget is spent', () => {
  assert.deepEqual(turnOutcome(false, 7, budget, 0, false), {
    outcome: null, offerPending: false,
  });
});

test('the last normal move offers unused extra moves before a loss', () => {
  assert.deepEqual(turnOutcome(false, budget, budget, 0, false), {
    outcome: null, offerPending: true,
  });
  assert.deepEqual(turnOutcome(false, budget, budget, 0, true), {
    outcome: 'LOST', offerPending: false,
  });
});

test('accepted extra moves extend the budget and classify the outcome', () => {
  assert.deepEqual(turnOutcome(false, budget, budget, 3, true), {
    outcome: null, offerPending: false,
  });
  assert.deepEqual(turnOutcome(true, budget + 1, budget, 3, true), {
    outcome: 'SOLVED_EXTRA', offerPending: false,
  });
  assert.deepEqual(turnOutcome(false, budget + 3, budget, 3, true), {
    outcome: 'LOST', offerPending: false,
  });
});
