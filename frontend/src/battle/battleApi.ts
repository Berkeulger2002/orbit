import { apiBase, ApiError, type Session } from '../api.ts';
import type { CellState, Level } from '../game/game.ts';

export type BattleTurnEvent = {
  turn: number;
  seat: number;
  kind: 'MOVE' | 'LETTER_JOKER' | 'TIMEOUT';
  points: number;
  letters: number;
  completedWords: string[];
  speedBonus: number;
  from?: number | null;
  to?: number | null;
  lettersAfter?: string[];
  statesAfter?: CellState[];
  scoresAfter?: number[];
};

export type BattleView = {
  matchId: string;
  createdAt: string;
  status: 'WAITING' | 'ACTIVE' | 'FINISHED' | 'CANCELLED';
  yourSeat: number;
  opponentUsername: string | null;
  turnSeat: number;
  bonusTurn: boolean;
  version: number;
  turnsPlayed: number;
  deadlineAt: string | null;
  serverNow: string;
  scores: number[];
  letters: string[];
  states: CellState[];
  board: Pick<Level, 'cols' | 'rows' | 'cells' | 'words'> | null;
  lastAward: { seat: number; points: number; letters: number;
    words: number; timeout: boolean; speedBonus: number } | null;
  winnerSeat: number | null;
  yourReconnectDeadline: string | null;
  opponentReconnectDeadline: string | null;
  forfeitedSeat: number | null;
  finishReason: 'SOLVED' | 'TIMEOUT_STREAK' | 'RESIGNED' | 'DISCONNECTED' | null;
  owlAvailable: boolean;
  letterJokerAvailable: boolean;
  owlHint: { wordId: number; clue: string } | null;
  turnHistory?: BattleTurnEvent[];
};

export type BattleInvite = {
  id: string;
  fromUsername: string;
  toUsername: string;
  rematchOf: string | null;
  expiresAt: string;
};

export type BattleLobby = {
  username: string | null;
  incoming: BattleInvite[];
  outgoing: BattleInvite[];
};

export type RematchResult = {
  invite: BattleInvite | null;
  match: BattleView | null;
};

async function battleRequest<T = BattleView>(path: string, session: Session,
                             method = 'GET', body?: unknown): Promise<T | null> {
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
  return response.json() as Promise<T>;
}

export const currentBattle = (session: Session) => battleRequest('/current', session);
export const searchBattle = (session: Session) => battleRequest('/search', session, 'POST');
export const cancelBattleSearch = (session: Session) =>
  battleRequest('/cancel', session, 'POST');
export const resignBattle = (session: Session, matchId: string) =>
  battleRequest(`/${encodeURIComponent(matchId)}/resign`, session, 'POST');
export const battleMove = (session: Session, match: BattleView, from: number, to: number,
                           moveId: string) =>
  battleRequest(`/${encodeURIComponent(match.matchId)}/move`, session, 'POST', {
    moveId, expectedVersion: match.version, from, to,
  });
export const useBattleOwl = (session: Session, match: BattleView, wordId: number) =>
  battleRequest(`/${encodeURIComponent(match.matchId)}/owl`, session, 'POST', {
    wordId, expectedVersion: match.version,
  });
export const useBattleLetterJoker = (session: Session, match: BattleView, target: number) =>
  battleRequest(`/${encodeURIComponent(match.matchId)}/letter-joker`, session, 'POST', {
    target, expectedVersion: match.version,
  });

export const battleLobby = (session: Session) =>
  battleRequest<BattleLobby>('/lobby', session);
export const setBattleUsername = (session: Session, username: string) =>
  battleRequest<{ username: string }>('/username', session, 'PUT', { username });
export const inviteBattlePlayer = (session: Session, username: string) =>
  battleRequest<BattleInvite>('/invite', session, 'POST', { username });
export const acceptBattleInvite = (session: Session, id: string) =>
  battleRequest(`/invites/${encodeURIComponent(id)}/accept`, session, 'POST');
export const declineBattleInvite = (session: Session, id: string) =>
  battleRequest<void>(`/invites/${encodeURIComponent(id)}/decline`, session, 'POST');
export const cancelBattleInvite = (session: Session, id: string) =>
  battleRequest<void>(`/invites/${encodeURIComponent(id)}/cancel`, session, 'POST');
export const requestBattleRematch = (session: Session, matchId: string) =>
  battleRequest<RematchResult>(`/${encodeURIComponent(matchId)}/rematch`, session, 'POST');
export const BATTLE_EMOTES = [
  { id: 'thumbs_up', label: '👍' },
  { id: 'fire', label: '🔥' },
  { id: 'clap', label: '👏' },
  { id: 'think', label: '🤔' },
  { id: 'gg', label: '🤝' },
  { id: 'sweat', label: '😅' },
] as const;

export type BattleEmoteId = (typeof BATTLE_EMOTES)[number]['id'];
export const BATTLE_CHAT_PRESETS = [
  { id: 'hello', label: 'Merhaba!' },
  { id: 'nice_move', label: 'İyi hamle!' },
  { id: 'good_luck', label: 'Bol şans!' },
  { id: 'good_game', label: 'Güzel oyun!' },
  { id: 'repeat', label: 'Rövanş isterim' },

] as const;

export type BattleChatPresetId = (typeof BATTLE_CHAT_PRESETS)[number]['id'];
export function battleSocketUrl(): string {
  const base = new URL(apiBase || window.location.origin, window.location.origin);
  base.protocol = base.protocol === 'https:' ? 'wss:' : 'ws:';
  base.pathname = '/api/battle/ws';
  base.search = '';
  return base.toString();
}
