import { applySwap, canSwap, fingerprint, isSolved, type Level, type Outcome } from './game.ts';
import type { Session } from '../api.ts';

export type Progress = {
  fingerprint: string;
  swaps: number[][];
  outcome: Outcome | null;
  startedAt: number;
  finishedAt: number | null;
  synced: boolean;
  verified?: boolean;
  retryNumber?: number;
};

function read<T>(key: string): T | null {
  try { return JSON.parse(localStorage.getItem(key) || 'null') as T | null; }
  catch { return null; }
}
function write(key: string, value: unknown): void {
  try { localStorage.setItem(key, JSON.stringify(value)); } catch { /* Oyun yine oynanabilir. */ }
}

export const dayKey = (level: Level) => `orbit:v1:day:${level.date}`;

export function loadProgress(level: Level): Progress | null {
  const stored = read<Progress>(dayKey(level));
  if (!stored || stored.fingerprint !== fingerprint(level) || !Array.isArray(stored.swaps)) return null;
  let letters = [...level.start];
  for (const swap of stored.swaps) {
    if (!Array.isArray(swap) || swap.length !== 2 || !canSwap(level, letters, swap[0], swap[1])) return null;
    letters = applySwap(letters, swap[0], swap[1]);
  }
  if (stored.swaps.length > level.budget || (stored.outcome === 'SOLVED' && !isSolved(level, letters))
    || (stored.outcome === 'LOST' && (isSolved(level, letters) || stored.swaps.length !== level.budget))) return null;
  return stored;
}

export function saveProgress(level: Level, progress: Progress): void { write(dayKey(level), progress); }
export function clearDemo(level: Level): void {
  try { localStorage.removeItem(dayKey(level)); } catch { /* Ignore. */ }
}
export function loadSession(): Session | null {
  const session = read<Session>('orbit:v1:guest');
  return session?.token && session?.userId && Date.parse(session.expiresAt) > Date.now()
    ? session : null;
}
export function saveSession(session: Session): void { write('orbit:v1:guest', session); }
