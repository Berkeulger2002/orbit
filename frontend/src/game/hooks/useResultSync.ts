import { useState, type Dispatch, type SetStateAction } from 'react';
import {
  getSummary, isDemo, startGame, submitResult, type Summary,
} from '../../api.ts';
import type { Level } from '../game.ts';
import { saveProgress, type Progress } from '../storage.ts';
import { withSession } from '../gameFlow.ts';
import { hostEvent, showEndAd } from '../../host/bridge.ts';

export function useResultSync(
  setProgress: Dispatch<SetStateAction<Progress | null>>,
  setSummary: Dispatch<SetStateAction<Summary | null>>,
) {
  const [syncing, setSyncing] = useState(false);
  const [syncError, setSyncError] = useState('');

  async function syncResult(
      day: Level,
      saved: Progress
  ) {
    const outcome = saved.outcome;
    if (isDemo || !outcome || saved.synced) return;

    setSyncing(true);
    setSyncError('');

    try {
      const duration = Math.max(
          0,
          Math.floor(
              ((saved.finishedAt || Date.now()) -
                  saved.startedAt) /
              1000
          )
      );

      const { value: result, session } = await withSession(async current => {
        await startGame(day, current);
        return submitResult(
            day,
            current,
            saved.swaps,
            outcome,
            duration,
            saved.extraMoves ?? 0,
            saved.adProof
        );
      });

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
          outcome, movesLeft: result.movesLeft });
        showEndAd(day.date, outcome);
        setSummary(
            await getSummary(session).catch(() => null)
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

  return { syncing, syncError, syncResult };
}
