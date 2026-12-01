import type { Level, Outcome } from './game/game.ts';

export const apiBase =
    (import.meta.env.VITE_ORBIT_API_BASE_URL as string | undefined)
        ?.replace(/\/$/, '') || '';

export const isDemo = !apiBase;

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

export type RetryRun = {
  retryNumber: number;
  status: string;
};

export type RetryStats = {
  retries: number;
  completed: number;
  solved: number;
  successPercent: number;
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

async function request<T>(
    path: string,
    method = 'GET',
    body?: unknown,
    token?: string
): Promise<T> {
  let response: Response;

  try {
    response = await fetch(`${apiBase}${path}`, {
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

    throw Error(
        error?.message ||
        error?.detail ||
        (missingToday
            ? 'Bugünün bulmacası hazır değil.'
            : `${method} ${path} başarısız (HTTP ${response.status}).`)
    );
  }

  if (response.status === 204) {
    return undefined as T;
  }

  return response.json() as Promise<T>;
}

export const getLevel = () =>
    request<Level>('/api/level/today?lang=tr');

export const getLevelByDate = (date: string) =>
    request<Level>(
        `/api/level?date=${encodeURIComponent(date)}&lang=tr`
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
        '/api/start',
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
    extraMoves: 0 | 3 = 0
) =>
    request<ResultResponse>(
        '/api/result',
        'POST',
        {
          userId: session.userId,
          date: level.date,
          puzzleId: level.puzzleId,
          revision: level.revision,
          swaps,
          extraMoves,
          outcome,
          durationSec,
          platform: 'web',
          appVersion: '0.1.0',
        },
        session.token
    );

export const startRetry = (level: Level, session: Session) =>
    request<RetryRun>(
        '/api/retry/start',
        'POST',
        {
          userId: session.userId,
          date: level.date,
          puzzleId: level.puzzleId,
          revision: level.revision,
        },
        session.token
    );

export const submitRetry = (
    level: Level,
    session: Session,
    retryNumber: number,
    swaps: number[][],
    outcome: Outcome,
    durationSec: number,
    extraMoves: 0 | 3 = 0
) =>
    request<ResultResponse>(
        '/api/retry/result',
        'POST',
        {
          userId: session.userId,
          date: level.date,
          puzzleId: level.puzzleId,
          revision: level.revision,
          retryNumber,
          swaps,
          extraMoves,
          outcome,
          durationSec,
        },
        session.token
    );

export const getRetryStats = (session: Session) =>
    request<RetryStats>(
        `/api/retry/stats?userId=${encodeURIComponent(session.userId)}`,
        'GET',
        undefined,
        session.token
    );

export const getSummary = (session: Session) =>
    request<Summary>(
        `/api/user-summary?userId=${encodeURIComponent(session.userId)}`,
        'GET',
        undefined,
        session.token
    );
