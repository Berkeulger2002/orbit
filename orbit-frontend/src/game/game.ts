export type CellState = 'IN_PLACE' | 'IN_WORD' | 'ELSEWHERE';
export type Outcome = 'SOLVED' | 'SOLVED_EXTRA' | 'LOST';
export type Level = {
  schemaVersion: number;
  puzzleId: number;
  revision: number;
  date: string;
  langCode: string;
  cols: number;
  rows: number;
  cells: { id: number; x: number; y: number }[];
  words: { id: number; dir: 'H' | 'V'; cells: number[] }[];
  start: string[];
  solution: string[];
  par: number;
  budget: number;
};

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

export function parseLevel(value: unknown): Level {
  if (!value || typeof value !== 'object') throw Error('Bölüm verisi okunamadı.');
  const level = value as Level;
  const n = level.cells?.length;
  if (level.schemaVersion !== 1 || level.langCode !== 'tr' || !Number.isInteger(level.puzzleId)
    || !Number.isInteger(level.revision) || typeof level.date !== 'string'
    || !Number.isInteger(level.cols) || !Number.isInteger(level.rows)
    || level.cols < 1 || level.cols > 6 || level.rows < 1 || level.rows > 8
    || !Number.isInteger(n) || n < 2 || !Array.isArray(level.words)
    || !Array.isArray(level.start) || !Array.isArray(level.solution)
    || level.start.length !== n || level.solution.length !== n
    || !Number.isInteger(level.budget) || level.budget < 1
    || !Number.isInteger(level.par) || level.par < 1
    || level.cells.some((cell, id) => cell.id !== id || !Number.isInteger(cell.x)
      || !Number.isInteger(cell.y) || cell.x < 0 || cell.y < 0
      || cell.x >= level.cols || cell.y >= level.rows)
    || level.words.some(word => !['H', 'V'].includes(word.dir)
      || !Array.isArray(word.cells) || word.cells.some(id => !Number.isInteger(id) || id < 0 || id >= n))
    || [...level.start, ...level.solution].some(letter => typeof letter !== 'string' || letter.length !== 1)) {
    throw Error('Bölüm sözleşmesi beklenen biçimde değil.');
  }
  return level;
}

export function fingerprint(level: Level): string {
  return JSON.stringify([level.puzzleId, level.revision, level.start, level.solution, level.cells, level.words]);
}

export function computeStates(level: Level, letters: readonly string[]): CellState[] {
  const states: CellState[] = letters.map((letter, id) =>
    letter === level.solution[id] ? 'IN_PLACE' : 'ELSEWHERE');
  const missing = new Map<number, string[]>();
  for (const word of level.words) {
    missing.set(word.id, word.cells.filter(id => states[id] !== 'IN_PLACE')
      .map(id => level.solution[id]));
  }
  const readingOrder = [...level.cells].sort((a, b) => a.y - b.y || a.x - b.x);
  for (const cell of readingOrder) {
    if (states[cell.id] === 'IN_PLACE') continue;
    for (const word of level.words.filter(w => w.cells.includes(cell.id))
      .sort((a, b) => (a.dir === 'H' ? 0 : 1) - (b.dir === 'H' ? 0 : 1))) {
      const list = missing.get(word.id)!;
      const index = list.indexOf(letters[cell.id]);
      if (index >= 0) {
        states[cell.id] = 'IN_WORD';
        list.splice(index, 1);
        break;
      }
    }
  }
  return states;
}

export function canSwap(level: Level, letters: readonly string[], a: number, b: number): boolean {
  return Number.isInteger(a) && Number.isInteger(b) && a !== b
    && a >= 0 && b >= 0 && a < letters.length && b < letters.length
    && letters[a] !== letters[b]
    && letters[a] !== level.solution[a] && letters[b] !== level.solution[b];
}

export function applySwap(letters: readonly string[], a: number, b: number): string[] {
  const next = [...letters];
  [next[a], next[b]] = [next[b], next[a]];
  return next;
}

export function isSolved(level: Level, letters: readonly string[]): boolean {
  return letters.every((letter, id) => letter === level.solution[id]);
}
