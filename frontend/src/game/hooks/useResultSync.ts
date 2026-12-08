import { useState, type Dispatch, type SetStateAction } from 'react';
import {
  getSummary, getRetryStats, isDemo, startGame,
  submitResult, submitRetry, type RetryStats, type Summary,
} from '../../api.ts';
import type { Level } from '../game.ts';
import { saveProgress, type Progress } from '../storage.ts';
import { ensureSession } from '../gameFlow.ts';
import { hostEvent, showEndAd } from '../../host/bridge.ts';

export function useResultSync(
  setProgress: Dispatch<SetStateAction<Progress | null>>,
  setSummary: Dispatch<SetStateAction<Summary | null>>,
  setRetryStats: Dispatch<SetStateAction<RetryStats | null>>,
) {
  const [syncing, setSyncing] = useState(false);
  const [syncError, setSyncError] = useState('');

  async function syncResult(
      day: Level,
      saved: Progress
  ) {
    if (isDemo || !saved.outcome || saved.synced) return;

    setSyncing(true);
    setSyncError('');

    try {
      const session = await ensureSession();

      if (!saved.retryNumber) {
        await startGame(day, session);
      }

      const duration = Math.max(
          0,
          Math.floor(
              ((saved.finishedAt || Date.now()) -
                  saved.startedAt) /
              1000
          )
      );

      const result = saved.retryNumber
          ? await submitRetry(
              day,
              session,
              saved.retryNumber,
              saved.swaps,
              saved.outcome,
              duration,
              saved.extraMoves ?? 0,
              saved.adProof
          )
          : await submitResult(
              day,
              session,
              saved.swaps,
              saved.outcome,
              duration,
              saved.extraMoves ?? 0,
              saved.adProof
          );

      const updated = {
        ...saved,
        synced: true,
        verified: result.verified,
      };

      saveProgress(day, updated);

      setProgress(current =>
          current?.finishedAt === saved.finishedAt
              ? updated
              : current
      );

      if (!result.verified) {
        setSyncError(
            'Sonuç sunucu tarafından doğrulanamadı.'
        );
      } else {
        hostEvent('ORBIT_GAME_FINISHED', { date: day.date,
          puzzleId: day.puzzleId, revision: day.revision,
          outcome: saved.outcome, movesLeft: result.movesLeft });
        showEndAd(day.date, saved.outcome);
        setSummary(
            await getSummary(session).catch(() => null)
        );
        setRetryStats(
            await getRetryStats(session).catch(() => null)
        );
      }
    } catch {
      setSyncError(
          'Sonuç gönderilemedi. Bağlantı gelince tekrar dene.'
      );
    } finally {
      setSyncing(false);
    }
  }

  return { syncing, syncError, setSyncing, setSyncError, syncResult };
}
