import type { Outcome } from './game.ts';

export function turnOutcome(
  solved: boolean,
  swapsUsed: number,
  budget: number,
  extraMoves: 0 | 3,
  rewardClaimed: boolean,
): { outcome: Outcome | null; offerPending: boolean } {
  const budgetExhausted = swapsUsed === budget + extraMoves;
  const offerPending = !solved && budgetExhausted
    && extraMoves === 0 && !rewardClaimed;
  const outcome = solved
    ? extraMoves === 3 ? 'SOLVED_EXTRA' : 'SOLVED'
    : budgetExhausted && !offerPending ? 'LOST' : null;

  return { outcome, offerPending };
}
