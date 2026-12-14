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
  extraMoves?: 0 | 3;
  adProof?: string;
  offerPending?: boolean;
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
  const stored = read<Progress & { retryNumber?: number }>(dayKey(level));
  if (stored?.retryNumber) return null;
  if (!stored || stored.fingerprint !== fingerprint(level) || !Array.isArray(stored.swaps)) return null;
  let letters = [...level.start];
  for (const swap of stored.swaps) {
    if (!Array.isArray(swap) || swap.length !== 2 || !canSwap(level, letters, swap[0], swap[1])) return null;
    letters = applySwap(letters, swap[0], swap[1]);
  }
  const extra = stored.extraMoves ?? 0;
  if ((extra !== 0 && extra !== 3) || stored.swaps.length > level.budget + extra
    || (extra === 3 && stored.swaps.length < level.budget)
    || (stored.offerPending && (extra !== 0 || stored.outcome !== null
      || stored.swaps.length !== level.budget || isSolved(level, letters)))
    || (stored.outcome === 'SOLVED' && (extra !== 0 || !isSolved(level, letters)))
    || (stored.outcome === 'SOLVED_EXTRA' && (extra !== 3
      || stored.swaps.length <= level.budget || !isSolved(level, letters)))
    || (stored.outcome === 'LOST' && (isSolved(level, letters)
      || stored.swaps.length !== level.budget + extra))) return null;
  return stored;
}

function rewardKey(level: Level, userId: string): string {
  return `orbit:v1:extra:${userId}:${level.date}`;
}

export function extraMovesClaimed(level: Level, userId: string): boolean {
  try { return localStorage.getItem(rewardKey(level, userId)) === '1'; }
  catch { return false; }
}

export function claimExtraMoves(level: Level, userId: string): void {
  try { localStorage.setItem(rewardKey(level, userId), '1'); }
  catch { /* Oyun yine oynanabilir. */ }
}

export function saveProgress(level: Level, progress: Progress): void { write(dayKey(level), progress); }
export function clearDemo(level: Level): void {
  try {
    localStorage.removeItem(dayKey(level));
    localStorage.removeItem(rewardKey(level, 'demo'));
  } catch { /* Ignore. */ }
}
export function loadSession(): Session | null {
  const session = read<Session>('orbit:v1:guest');
  return session?.token && session?.userId && Date.parse(session.expiresAt) > Date.now()
    ? session : null;
}
export function saveSession(session: Session): void { write('orbit:v1:guest', session); }
export function clearSession(session: Session): void {
  try {
    if (loadSession()?.token === session.token) {
      localStorage.removeItem('orbit:v1:guest');
    }
  } catch { /* Oturum tekrar açılmayı deneyebilir. */ }
}

const tutorialKey = 'orbit:v1:tutorial-complete';

export function tutorialSeen(): boolean {
  try { return localStorage.getItem(tutorialKey) === '1'; }
  catch { return false; }
}

export function markTutorialSeen(): void {
  try { localStorage.setItem(tutorialKey, '1'); }
  catch { /* Sonraki açılışta tekrar gösterilir. */ }
}
