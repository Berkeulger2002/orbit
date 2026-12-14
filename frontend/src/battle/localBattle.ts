import { applySwap, canSwap, isSolved, type Level } from '../game/game.ts';

export const LOCAL_BATTLE_RULES = {
  letterPoints: 2,
  wordBonus: 10,
  maxTurns: 18,
} as const;

export type Player = 0 | 1;
export type LocalBattleState = {
  letters: string[];
  scores: [number, number];
  turn: Player;
  firstPlayer: Player;
  turnsPlayed: number;
  finished: 'SOLVED' | 'TURN_LIMIT' | null;
  lastAward: { player: Player; points: number; letters: number; words: number } | null;
};

export type LocalMoveResult =
  | { accepted: true; state: LocalBattleState }
  | { accepted: false; state: LocalBattleState;
      reason: 'FINISHED' | 'NOT_YOUR_TURN' | 'INVALID_SWAP' };

export function startLocalBattle(level: Level, firstPlayer: Player = 0): LocalBattleState {
  return {
    letters: [...level.start],
    scores: [0, 0],
    turn: firstPlayer,
    firstPlayer,
    turnsPlayed: 0,
    finished: null,
    lastAward: null,
  };
}

export function playLocalMove(
  level: Level,
  state: LocalBattleState,
  player: Player,
  from: number,
  to: number,
): LocalMoveResult {
  if (state.finished) return { accepted: false, state, reason: 'FINISHED' };
  if (player !== state.turn) {
    return { accepted: false, state, reason: 'NOT_YOUR_TURN' };
  }
  if (!canSwap(level, state.letters, from, to)) {
    return { accepted: false, state, reason: 'INVALID_SWAP' };
  }

  const letters = applySwap(state.letters, from, to);
  const newlyCorrect = letters.reduce((count, letter, id) =>
    count + Number(letter === level.solution[id]
      && state.letters[id] !== level.solution[id]), 0);
  const newlyCompleted = level.words.filter(word =>
    word.cells.every(id => letters[id] === level.solution[id])
    && !word.cells.every(id => state.letters[id] === level.solution[id])).length;
  const points = newlyCorrect * LOCAL_BATTLE_RULES.letterPoints
    + newlyCompleted * LOCAL_BATTLE_RULES.wordBonus;
  const scores: [number, number] = [...state.scores];
  scores[player] += points;
  const turnsPlayed = state.turnsPlayed + 1;
  const finished = isSolved(level, letters)
    ? 'SOLVED' : turnsPlayed >= LOCAL_BATTLE_RULES.maxTurns
      ? 'TURN_LIMIT' : null;

  return {
    accepted: true,
    state: {
      ...state,
      letters,
      scores,
      turnsPlayed,
      finished,
      turn: player === 0 ? 1 : 0,
      lastAward: { player, points, letters: newlyCorrect, words: newlyCompleted },
    },
  };
}

export function localWinner(state: LocalBattleState): Player | null {
  if (!state.finished || state.scores[0] === state.scores[1]) return null;
  return state.scores[0] > state.scores[1] ? 0 : 1;
}
