import { useCallback, useEffect, useState } from 'react';
import {
  getLevel, getLevelByDate, getSummary, getRetryStats, isDemo,
  startGame, startRetry,
  type ArchiveDay, type RetryStats, type Session, type Summary,
} from '../../api.ts';
import {
  applySwap, canSwap, isSolved, parseLevel, type Level,
} from '../game.ts';
import { demoLevel } from '../../demo/demoLevel.ts';
import { turnOutcome } from '../turnOutcome.ts';
import {
  claimExtraMoves, clearDemo, extraMovesClaimed, loadProgress,
  loadSession, saveProgress, type Progress,
} from '../storage.ts';
import {
  completedWordWave, ensureSession, freshProgress, replay,
  type WordWave,
} from '../gameFlow.ts';
import { useResultSync } from './useResultSync.ts';
import { hostConfigured, hostEvent, hostUserId, requestRewardedAd } from '../../host/bridge.ts';

export function useGameController() {
  const [level, setLevel] = useState<Level | null>(null);
  const [progress, setProgress] =
      useState<Progress | null>(null);
  const [selected, setSelected] =
      useState<number | null>(null);
  const [notice, setNotice] = useState(
      'İki harfe dokun, yerlerini değiştir.'
  );
  const [error, setError] = useState('');
  const [loading, setLoading] = useState(true);
  const [adBusy, setAdBusy] = useState(false);
  const [showHelp, setShowHelp] = useState(true);
  const [showStats, setShowStats] = useState(false);
  const [showArchive, setShowArchive] = useState(false);
  const [archiveSession, setArchiveSession] =
      useState<Session | null>(null);
  const [archiveError, setArchiveError] = useState('');
  const [requestedDate, setRequestedDate] =
      useState<string | undefined>();
  const [todayDate, setTodayDate] = useState('');
  const closeArchive = useCallback(
      () => setShowArchive(false),
      []
  );

  const [summary, setSummary] =
      useState<Summary | null>(null);
  const [retryStats, setRetryStats] =
      useState<RetryStats | null>(null);
  const { syncing, syncError, setSyncing, setSyncError, syncResult } =
      useResultSync(setProgress, setSummary, setRetryStats);
  const [wordWave, setWordWave] =
      useState<WordWave | null>(null);

  async function boot(date?: string, replayCompleted = false) {
    setLoading(true);
    setError('');
    setRequestedDate(date);
    setSelected(null);
    setWordWave(null);

    try {
      const archiveUser = !isDemo && date ? await ensureSession() : null;
      const day = parseLevel(
          isDemo
              ? demoLevel
              : await (date
                  ? getLevelByDate(date, archiveUser!)
                  : getLevel())
      );

      let saved =
          loadProgress(day) || freshProgress(day);

      if (!isDemo) {
        const session = archiveUser ?? await ensureSession();

        if (replayCompleted) {
          const run = await startRetry(day, session);
          if (saved.retryNumber !== run.retryNumber) {
            saved = { ...freshProgress(day), retryNumber: run.retryNumber };
            saveProgress(day, saved);
          }
        } else if (!saved.retryNumber) {
          await startGame(day, session);
          hostEvent('ORBIT_GAME_STARTED', { date: day.date,
            puzzleId: day.puzzleId, revision: day.revision });
        }

        setArchiveSession(session);

      }

      if (!date) {
        setTodayDate(day.date);
      }

      setNotice(
          'İki harfe dokun, yerlerini değiştir.'
      );
      setLevel(day);
      setProgress(saved);
      setLoading(false);

      if (!isDemo && saved.outcome && !saved.synced) {
        void syncResult(day, saved);
      }
    } catch (cause) {
      setError(
          cause instanceof Error
              ? cause.message
              : 'Bulmaca yüklenemedi.'
      );
      setLoading(false);
    }
  }

  useEffect(() => {
    void boot();
  }, []);

  useEffect(() => {
    if (
        !level ||
        !progress?.outcome ||
        progress.synced ||
        isDemo
    ) {
      return;
    }

    const retry = () => {
      void syncResult(level, progress);
    };

    window.addEventListener('online', retry);

    return () => {
      window.removeEventListener('online', retry);
    };
  }, [level, progress]);

  const letters =
      level && progress
          ? replay(level, progress.swaps)
          : [];

  const movesLeft =
      level && progress
          ? Math.max(
              0,
              level.budget + (progress.extraMoves ?? 0) - progress.swaps.length
          )
          : 0;

  function chooseCell(id: number) {
    if (!level || !progress || progress.outcome || progress.offerPending) {
      return;
    }

    if (selected === null) {
      setSelected(id);
      setNotice(
          'Şimdi değiştirmek istediğin ikinci harfe dokun.'
      );
      return;
    }

    setSelected(null);

    if (selected === id) {
      setNotice('Seçim kaldırıldı.');
      return;
    }

    if (letters[selected] === letters[id]) {
      setNotice(
          'Aynı harfler yer değiştiremez.'
      );
      return;
    }

    if (!canSwap(level, letters, selected, id)) {
      setNotice(
          'Yerindeki harfler kilitli. Başka bir harf seç.'
      );
      return;
    }

    const nextLetters = applySwap(
        letters,
        selected,
        id
    );

    const swaps = [
      ...progress.swaps,
      [selected, id],
    ];

    const waveDelays = completedWordWave(
        level,
        letters,
        nextLetters
    );

    const { outcome, offerPending } = turnOutcome(
        isSolved(level, nextLetters),
        swaps.length,
        level.budget,
        progress.extraMoves ?? 0,
        extraMovesClaimed(level,
            isDemo ? 'demo' : hostUserId() ?? loadSession()?.userId ?? 'guest')
    );

    const next = {
      ...progress,
      swaps,
      outcome,
      offerPending,
      finishedAt: outcome
          ? Date.now()
          : null,
      synced: isDemo && !!outcome,
    };

    saveProgress(level, next);

    setWordWave(
        waveDelays
            ? {
              sequence: swaps.length,
              delays: waveDelays,
            }
            : null
    );

    setProgress(next);

    setNotice(
        outcome === 'SOLVED' || outcome === 'SOLVED_EXTRA'
            ? 'Harika! Bulmaca çözüldü.'
            : offerPending
                ? 'Hamlelerin bitti. Ek hamle seçeneğini kullanabilirsin.'
                : outcome === 'LOST'
                ? 'Hamlelerin bitti.'
                : `${letters[selected]} ile ${letters[id]} yer değiştirdi. ${level.budget + (progress.extraMoves ?? 0) - swaps.length} hamle kaldı.`
    );

    if (outcome) {
      void syncResult(level, next);
    }
  }

  async function acceptExtraMoves() {
    if (!level || !progress?.offerPending || adBusy) return;
    let adProof: string | undefined;
    if (!isDemo) {
      if (!hostConfigured) {
        setNotice('Reklam için host uygulaması gerekli.');
        return;
      }
      try {
        setAdBusy(true);
        adProof = await requestRewardedAd(level.date, level.revision);
      } catch (cause) {
        setNotice(cause instanceof Error ? cause.message : 'Reklam tamamlanmadı.');
        return;
      } finally {
        setAdBusy(false);
      }
    }
    claimExtraMoves(level, isDemo ? 'demo' : hostUserId() ?? loadSession()?.userId ?? 'guest');
    const next: Progress = { ...progress, extraMoves: 3, offerPending: false, adProof };
    saveProgress(level, next);
    setProgress(next);
    setNotice('3 ek hamle kazandın. Oyuna devam et!');
  }

  function declineExtraMoves() {
    if (!level || !progress?.offerPending) return;
    const next: Progress = {
      ...progress,
      offerPending: false,
      outcome: 'LOST',
      finishedAt: Date.now(),
      synced: isDemo,
    };
    saveProgress(level, next);
    setProgress(next);
    setNotice('Hamlelerin bitti.');
    if (!isDemo) void syncResult(level, next);
  }

  async function openStats() {
    setShowStats(true);

    if (!isDemo) {
      try {
        const session = await ensureSession();
        const [overview, retries] =
            await Promise.all([
              getSummary(session),
              getRetryStats(session),
            ]);

        setSummary(overview);
        setRetryStats(retries);
      } catch {
        // Açık panel bağlantı hatasını gösterir.
      }
    }
  }

  async function retryPuzzle() {
    if (
        !level ||
        !progress ||
        !progress.synced ||
        syncing
    ) {
      return;
    }

    setSyncing(true);
    setSyncError('');

    try {
      const run = await startRetry(
          level,
          await ensureSession()
      );

      const next = {
        ...freshProgress(level),
        retryNumber: run.retryNumber,
      };

      saveProgress(level, next);
      setProgress(next);
      setSelected(null);
      setWordWave(null);
      setNotice(
          'Yeni deneme başladı. İki harfe dokun.'
      );
    } catch (cause) {
      setSyncError(
          cause instanceof Error
              ? cause.message
              : 'Yeniden deneme başlatılamadı.'
      );
    } finally {
      setSyncing(false);
    }
  }

  async function openArchive() {
    setShowArchive(true);
    setArchiveError('');

    if (!isDemo) {
      try {
        setArchiveSession(
            await ensureSession()
        );
      } catch {
        setArchiveError(
            'Oyuncu oturumu açılamadı. Bağlantıyı kontrol edip yeniden dene.'
        );
      }
    }
  }

  function chooseArchive(day: ArchiveDay) {
    closeArchive();

    if (day.status === 'SOLVED' || day.status === 'SOLVED_EXTRA'
        || day.status === 'LOST') {
      void boot(day.date, true);
    } else if (level?.date !== day.date) {
      void boot(day.date);
    }
  }

  function returnToday() {
    closeArchive();

    if (
        !todayDate ||
        level?.date !== todayDate
    ) {
      void boot();
    }
  }

  function resetDemo() {
    if (!level || !isDemo) return;

    clearDemo(level);
    setProgress(freshProgress(level));
    setSelected(null);
    setWordWave(null);
    setNotice(
        'İki harfe dokun, yerlerini değiştir.'
    );
  }

  function closeHelp() {
    setShowHelp(false);
  }

  return {
    level, progress, selected, notice, error, loading, adBusy,
    showHelp, setShowHelp, showStats, setShowStats, showArchive,
    archiveSession, archiveError, requestedDate, todayDate,
    closeArchive, summary, retryStats, syncing, syncError, wordWave,
    letters, movesLeft, syncResult, boot, chooseCell,
    acceptExtraMoves, declineExtraMoves, openStats, retryPuzzle,
    openArchive, chooseArchive, returnToday, resetDemo, closeHelp,
    setSelected,
  };
}
