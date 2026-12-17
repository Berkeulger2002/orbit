export function battlePollDelay(status: string | null, socketReady: boolean): number {
  if (!socketReady) return 3000;
  return status === 'ACTIVE' || status === 'WAITING' ? 5000 : 60000;
}
