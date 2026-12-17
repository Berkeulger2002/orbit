type MatchIdentity = {
  matchId: string;
  status: 'WAITING' | 'ACTIVE' | 'FINISHED' | 'CANCELLED';
  version: number;
};

function priority(status: MatchIdentity['status']): number {
  if (status === 'ACTIVE') return 3;
  if (status === 'WAITING') return 2;
  if (status === 'FINISHED') return 1;
  return 0;
}

export function acceptBattleView<T extends MatchIdentity>(
  previous: T | null, incoming: T | null,
): T | null {
  if (!incoming) return previous;
  if (!previous) return incoming;
  if (incoming.matchId === previous.matchId) {
    return incoming.version >= previous.version ? incoming : previous;
  }
  // A newly joined match can be older than the player's cancelled search.
  // Prefer an open match, regardless of when its waiting room was created.
  return priority(incoming.status) >= priority(previous.status)
    ? incoming : previous;
}
