import type { Level } from '../game/game.ts';

export const demoLevel: Level = {
  schemaVersion: 1, puzzleId: 1, revision: 1, date: 'örnek', langCode: 'tr',
  cols: 4, rows: 4, par: 3, budget: 8,
  cells: [
    { id: 0, x: 1, y: 0 }, { id: 1, x: 0, y: 1 },
    { id: 2, x: 1, y: 1 }, { id: 3, x: 2, y: 1 },
    { id: 4, x: 3, y: 1 }, { id: 5, x: 1, y: 2 },
    { id: 6, x: 1, y: 3 },
  ],
  words: [
    { id: 0, dir: 'V', cells: [0, 2, 5, 6] },
    { id: 1, dir: 'H', cells: [1, 2, 3, 4] },
  ],
  solution: ['M', 'K', 'A', 'L', 'E', 'S', 'A'],
  start: ['A', 'E', 'A', 'S', 'K', 'L', 'M'],
};
