import { apiBase, ApiError, type Session } from '../api.ts';
import type { CellState, Level } from '../game/game.ts';

export type BattleView = {
  matchId: string;
  createdAt: string;
  status: 'WAITING' | 'ACTIVE' | 'FINISHED' | 'CANCELLED';
  yourSeat: number;
  turnSeat: number;
  version: number;
  turnsPlayed: number;
  maxTurns: number;
  deadlineAt: string | null;
  serverNow: string;
  scores: number[];
  letters: string[];
  states: CellState[];
  board: Pick<Level, 'cols' | 'rows' | 'cells' | 'words'> | null;
  lastAward: { seat: number; points: number; letters: number;
    words: number; timeout: boolean } | null;
  winnerSeat: number | null;
};

async function battleRequest(path: string, session: Session,
                             method = 'GET', body?: unknown): Promise<BattleView | null> {
  const response = await fetch(`${apiBase}/api/battle${path}`, {
    method,
    headers: {
      Authorization: `Bearer ${session.token}`,
      ...(body === undefined ? {} : { 'Content-Type': 'application/json' }),
    },
    body: body === undefined ? undefined : JSON.stringify(body),
  });
  if (response.status === 204) return null;
  if (!response.ok) {
    const error = await response.json().catch(() => null) as {
      message?: string; detail?: string;
    } | null;
    throw new ApiError(error?.message || error?.detail
      || `Battle isteği başarısız (HTTP ${response.status}).`,
      response.status);
  }
  return response.json() as Promise<BattleView>;
}

export const currentBattle = (session: Session) => battleRequest('/current', session);
export const searchBattle = (session: Session) => battleRequest('/search', session, 'POST');
export const cancelBattleSearch = (session: Session) =>
  battleRequest('/cancel', session, 'POST');
export const battleMove = (session: Session, match: BattleView, from: number, to: number,
                           moveId: string) =>
  battleRequest(`/${encodeURIComponent(match.matchId)}/move`, session, 'POST', {
    moveId, expectedVersion: match.version, from, to,
  });

export function battleSocketUrl(): string {
  const base = new URL(apiBase || window.location.origin, window.location.origin);
  base.protocol = base.protocol === 'https:' ? 'wss:' : 'ws:';
  base.pathname = '/api/battle/ws';
  base.search = '';
  return base.toString();
}
