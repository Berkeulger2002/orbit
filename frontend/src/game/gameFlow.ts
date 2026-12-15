import { ApiError, createGuest, type Session } from '../api.ts';
import { applySwap, fingerprint, type Level } from './game.ts';
import { clearSession, loadSession, saveSession, type Progress } from './storage.ts';
import { hostConfigured, hostSession } from '../host/bridge.ts';

let sessionPromise: Promise<Session> | null = null;

export function ensureSession(): Promise<Session> {
  if (hostConfigured) return hostSession();
  const existing = loadSession();
  if (existing) return Promise.resolve(existing);

  if (!sessionPromise) {
    sessionPromise = createGuest()
        .then(session => {
          saveSession(session);
          return session;
        })
        .finally(() => {
          sessionPromise = null;
        });
  }

  return sessionPromise;
}

export async function withSession<T>(
    operation: (session: Session) => Promise<T>
): Promise<{ value: T; session: Session }> {
  let session = await ensureSession();

  try {
    return { value: await operation(session), session };
  } catch (cause) {
    if (hostConfigured || !(cause instanceof ApiError) || cause.status !== 401) {
      throw cause;
    }

    clearSession(session);
    session = await ensureSession();
    return { value: await operation(session), session };
  }
}

export function replay(level: Level, swaps: number[][]): string[] {
  return swaps.reduce<string[]>(
      (letters, [a, b]) => applySwap(letters, a, b),
      [...level.start]
  );
}

export function freshProgress(level: Level): Progress {
  return {
    fingerprint: fingerprint(level),
    swaps: [],
    outcome: null,
    startedAt: Date.now(),
    finishedAt: null,
    synced: false,
  };
}

export function printDate(value: string): string {
  const [year, month, day] = value.split('-').map(Number);
  const date = new Date(Date.UTC(year, month - 1, day));

  return Number.isNaN(date.getTime())
      ? value
      : new Intl.DateTimeFormat('tr-TR', {
        day: 'numeric',
        month: 'long',
        year: 'numeric',
        timeZone: 'UTC',
      }).format(date);
}

export type WordWave = {
  sequence: number;
  delays: Record<number, number>;
};

function waveDelays(words: Level['words'], completed: Set<number>): Record<number, number> | null {
  const delays: Record<number, number> = {};
  words.filter(word => completed.has(word.id)).forEach((word, wordIndex) => {
    word.cells.forEach((id, letterIndex) => {
      const delay = wordIndex * 90 + letterIndex * 85;

      delays[id] = Math.min(
          delays[id] ?? Number.POSITIVE_INFINITY,
          delay
      );
    });
  });

  return completed.size > 0 ? delays : null;
}

export function completedWordWave(
    level: Level,
    before: readonly string[],
    after: readonly string[]
): Record<number, number> | null {
  const completed = new Set(level.words.filter(word =>
      word.cells.every(id => after[id] === level.solution[id]) &&
      !word.cells.every(id => before[id] === level.solution[id])
  ).map(word => word.id));
  return waveDelays(level.words, completed);
}

export function completedWordWaveFromStates(
    words: Level['words'],
    before: readonly string[],
    after: readonly string[]
): Record<number, number> | null {
  const completed = new Set(words.filter(word =>
      word.cells.every(id => after[id] === 'IN_PLACE') &&
      !word.cells.every(id => before[id] === 'IN_PLACE')
  ).map(word => word.id));
  return waveDelays(words, completed);
}
