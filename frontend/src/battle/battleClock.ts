export function remainingBattleSeconds(deadlineAt: string | null,
  serverNow: string, receivedAt: number, now: number): number {
  if (!deadlineAt) return 0;
  const deadline = Date.parse(deadlineAt);
  const serverTime = Date.parse(serverNow);
  if (!Number.isFinite(deadline) || !Number.isFinite(serverTime)) return 0;
  const estimatedServerTime = serverTime + Math.max(0, now - receivedAt);
  return Math.max(0, Math.ceil((deadline - estimatedServerTime) / 1000));
}
