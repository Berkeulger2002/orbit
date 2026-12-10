import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import test from 'node:test';

import {
  applySwap,
  canSwap,
  computeStates,
  isSolved,
} from './game.ts';
import { demoLevel } from '../demo/demoLevel.ts';

const stateCases = JSON.parse(readFileSync(
  new URL('../../../backend/test-fixtures/state-cases.json', import.meta.url),
  'utf8',
));

for (const stateCase of stateCases) {
  test(`states: ${stateCase.name}`, () => {
    const level = { ...demoLevel, ...stateCase };
    assert.deepEqual(computeStates(level, level.start), stateCase.states);
  });
}

test('only distinct, unlocked, in-range cells can be swapped', () => {
  assert.equal(canSwap(demoLevel, demoLevel.start, 3, 5), true);
  assert.equal(canSwap(demoLevel, demoLevel.start, 2, 3), false);
  assert.equal(canSwap(demoLevel, demoLevel.start, 3, 3), false);
  assert.equal(canSwap(demoLevel, demoLevel.start, -1, 3), false);
  assert.equal(canSwap(demoLevel, demoLevel.start, 3, 7), false);
  assert.equal(canSwap(demoLevel, demoLevel.start, 3.5, 5), false);

  const sameLetters = [...demoLevel.start];
  sameLetters[3] = sameLetters[0];
  assert.equal(canSwap(demoLevel, sameLetters, 0, 3), false);
});

test('three legal swaps solve the demo without mutating the start', () => {
  const start = [...demoLevel.start];
  let letters = start;

  assert.equal(isSolved(demoLevel, letters), false);
  for (const [a, b] of [[3, 5], [1, 4], [0, 6]]) {
    assert.equal(canSwap(demoLevel, letters, a, b), true);
    letters = applySwap(letters, a, b);
  }

  assert.deepEqual(letters, demoLevel.solution);
  assert.equal(isSolved(demoLevel, letters), true);
  assert.deepEqual(start, demoLevel.start);
  assert.notStrictEqual(letters, start);
});
