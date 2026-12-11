import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import test from 'node:test';

import { demoLevel } from '../demo/demoLevel.ts';
import { parseLevel } from '../game/game.ts';
import {
  LOCAL_BATTLE_RULES, localWinner, playLocalMove, startLocalBattle,
} from './localBattle.ts';

test('local example uses a generated five-word Battle board', () => {
  const candidate = JSON.parse(readFileSync(new URL('./local-level.json', import.meta.url)));
  const level = parseLevel({ ...candidate, puzzleId: 1, revision: 1,
    date: 'local', budget: LOCAL_BATTLE_RULES.maxTurns });
  assert.equal(level.cols, 6);
  assert.equal(level.rows, 6);
  assert.equal(level.words.length, 5);
  assert.ok(level.cells.length >= 18 && level.cells.length <= 25);
});

test('wrong valid swap remains on the shared board, awards zero, and passes the turn', () => {
  const start = startLocalBattle(demoLevel);
  const move = playLocalMove(demoLevel, start, 0, 0, 1);
  assert.equal(move.accepted, true);
  assert.deepEqual(start.letters, demoLevel.start);
  assert.deepEqual(move.state.letters.slice(0, 2), ['E', 'A']);
  assert.deepEqual(move.state.scores, [0, 0]);
  assert.equal(move.state.turn, 1);
  assert.deepEqual(move.state.lastAward, { player: 0, points: 0, letters: 0, words: 0 });
});

test('one newly correct letter earns two points', () => {
  const level = { ...demoLevel, solution: ['A', 'B', 'C'],
    start: ['B', 'C', 'A'], words: [{ id: 0, dir: 'H', cells: [0, 1, 2] }] };
  const move = playLocalMove(level, startLocalBattle(level), 0, 0, 2);
  assert.equal(move.accepted, true);
  assert.equal(move.state.lastAward.letters, 1);
  assert.equal(move.state.lastAward.points, 2);
});

test('two letters earn four points, and one new word adds ten', () => {
  const first = playLocalMove(demoLevel, startLocalBattle(demoLevel), 0, 3, 5);
  assert.equal(first.state.lastAward.points, 4);
  assert.equal(first.state.lastAward.letters, 2);
  const second = playLocalMove(demoLevel, first.state, 1, 1, 4);
  assert.equal(second.state.lastAward.points, 14);
  assert.equal(second.state.lastAward.words, 1);
  assert.deepEqual(second.state.scores, [4, 14]);

  const third = playLocalMove(demoLevel, second.state, 0, 0, 6);
  assert.equal(third.state.lastAward.words, 1);
  assert.deepEqual(third.state.scores, [18, 14]);
  assert.equal(third.state.finished, 'SOLVED');
  assert.equal(localWinner(third.state), 0);
});

test('one crossing letter completes two words without counting that cell twice', () => {
  const level = { ...demoLevel, solution: ['C', 'A', 'T', 'R', 'E', 'X'],
    start: ['C', 'X', 'T', 'R', 'E', 'A'],
    words: [{ id: 0, dir: 'H', cells: [0, 1, 2] },
      { id: 1, dir: 'V', cells: [1, 3, 4] }] };
  const move = playLocalMove(level, startLocalBattle(level), 0, 1, 5);
  assert.equal(move.state.lastAward.letters, 2);
  assert.equal(move.state.lastAward.words, 2);
  assert.equal(move.state.lastAward.points, 24);
});

test('invalid or out-of-turn moves leave the board and turn unchanged', () => {
  const state = startLocalBattle(demoLevel);
  const opponent = playLocalMove(demoLevel, state, 1, 3, 5);
  const locked = playLocalMove(demoLevel, state, 0, 2, 3);
  const same = playLocalMove(demoLevel, state, 0, 3, 3);
  assert.equal(opponent.reason, 'NOT_YOUR_TURN');
  assert.equal(locked.reason, 'INVALID_SWAP');
  assert.equal(same.reason, 'INVALID_SWAP');
  assert.strictEqual(opponent.state, state);
  assert.strictEqual(locked.state, state);
  assert.strictEqual(same.state, state);
});

test('turn limit ends an unfinished tied match', () => {
  let state = startLocalBattle(demoLevel);
  for (let turn = 0; turn < LOCAL_BATTLE_RULES.maxTurns; turn++) {
    const move = playLocalMove(demoLevel, state, state.turn, 0, 1);
    assert.equal(move.accepted, true);
    state = move.state;
  }
  assert.equal(state.finished, 'TURN_LIMIT');
  assert.deepEqual(state.scores, [0, 0]);
  assert.equal(localWinner(state), null);
  assert.equal(playLocalMove(demoLevel, state, state.turn, 0, 1).reason, 'FINISHED');
});
