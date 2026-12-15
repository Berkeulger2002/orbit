import type { Level, Outcome } from './game/game.ts';

export const apiBase =
    (import.meta.env.VITE_ORBIT_API_BASE_URL as string | undefined)
        ?.replace(/\/$/, '') || '';

export const isDemo = !apiBase;
const localApiProxy = import.meta.env.DEV
    && import.meta.env.VITE_ORBIT_ADMIN_PROXY === 'true';

export function isArchiveIstanbulDay(date: string, now = new Date()): boolean {
  const parts = new Intl.DateTimeFormat('en-US', {
    timeZone: 'Europe/Istanbul', year: 'numeric', month: '2-digit',
    day: '2-digit',
  }).formatToParts(now);
  const part = (name: string) => parts.find(item => item.type === name)!.value;
  const yesterday = new Date(Date.UTC(Number(part('year')),
    Number(part('month')) - 1, Number(part('day')) - 1));
  return date < yesterday.toISOString().slice(0, 10);
}

export type Session = {
  userId: string;
  token: string;
  expiresAt: string;
};

export type ResultResponse = {
  accepted: boolean;
  verified: boolean;
  movesLeft: number;
};

export type Summary = {
  played: number;
  solved: number;
  currentStreak: number;
  bestStreak: number;
};

export type ArchiveDay = {
  date: string;
  puzzleId: number;
  status: 'NOT_STARTED' | 'PLAYING' | 'SOLVED' | 'SOLVED_EXTRA' | 'LOST';
};

export type ArchiveResponse = {
  today: string;
  days: ArchiveDay[];
};

export class ApiError extends Error {
  constructor(message: string, public readonly status: number) {
    super(message);
    this.name = 'ApiError';
  }
}

async function request<T>(
    path: string,
    method = 'GET',
    body?: unknown,
    token?: string
): Promise<T> {
  let response: Response;

  try {
    response = await fetch(`${localApiProxy ? '' : apiBase}${path}`, {
      method,
      headers: {
        ...(body === undefined
            ? {}
            : { 'Content-Type': 'application/json' }),
        ...(token
            ? { Authorization: `Bearer ${token}` }
            : {}),
      },
      body: body === undefined ? undefined : JSON.stringify(body),
    });
  } catch {
    throw Error(
        'Backend bağlantısı kurulamadı. Uygulamanın çalıştığını ve API adresini kontrol et.'
    );
  }

  if (!response.ok) {
    const error = await response.json().catch(() => null) as {
      message?: string;
      detail?: string;
    } | null;

    const missingToday =
        response.status === 404 &&
        path.startsWith('/api/level/today');

    throw new ApiError(
        error?.message ||
        error?.detail ||
        (missingToday
            ? 'Bugünün bulmacası hazır değil.'
            : `${method} ${path} başarısız (HTTP ${response.status}).`),
        response.status
    );
  }

  if (response.status === 204) {
    return undefined as T;
  }

  return response.json() as Promise<T>;
}

export const getLevel = () =>
    request<Level>('/api/level/today?lang=tr');

export const getLevelByDate = (date: string, session: Session) =>
    request<Level>(
        isArchiveIstanbulDay(date)
            ? `/api/archive/level?date=${encodeURIComponent(date)}` +
              `&lang=tr&userId=${encodeURIComponent(session.userId)}`
            : `/api/level?date=${encodeURIComponent(date)}&lang=tr`,
        'GET', undefined, session.token
    );

export const getArchive = (session: Session) =>
    request<ArchiveResponse>(
        `/api/archive?userId=${encodeURIComponent(session.userId)}&lang=tr`,
        'GET',
        undefined,
        session.token
    );

export const createGuest = () =>
    request<Session>('/api/auth/guest', 'POST');

export const startGame = (level: Level, session: Session) =>
    request<void>(
        isArchiveIstanbulDay(level.date) ? '/api/archive/start' : '/api/start',
        'POST',
        {
          userId: session.userId,
          date: level.date,
          puzzleId: level.puzzleId,
          platform: 'web',
          appVersion: '0.1.0',
        },
        session.token
    );

export const submitResult = (
    level: Level,
    session: Session,
    swaps: number[][],
    outcome: Outcome,
    durationSec: number,
    extraMoves: 0 | 3 = 0,
    adProof?: string
) =>
    request<ResultResponse>(
        isArchiveIstanbulDay(level.date) ? '/api/archive/result' : '/api/result',
        'POST',
        {
          userId: session.userId,
          date: level.date,
          puzzleId: level.puzzleId,
          revision: level.revision,
          swaps,
          extraMoves,
          adProof,
          outcome,
          durationSec,
          platform: 'web',
          appVersion: '0.1.0',
        },
        session.token
    );

export const getSummary = (session: Session) =>
    request<Summary>(
        `/api/user-summary?userId=${encodeURIComponent(session.userId)}`,
        'GET',
        undefined,
        session.token
    );
