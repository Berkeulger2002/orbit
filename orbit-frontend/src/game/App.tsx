import { useCallback, useEffect, useState } from 'react';
import {
  createGuest,
  getLevel,
  getLevelByDate,
  getSummary,
  getRetryStats,
  isDemo,
  startGame,
  startRetry,
  submitResult,
  submitRetry,
  type RetryStats,
  type Session,
  type Summary,
} from '../api.ts';
import {
  applySwap,
  canSwap,
  computeStates,
  demoLevel,
  fingerprint,
  isSolved,
  parseLevel,
  type Level,
  type Outcome,
} from './game.ts';
import {
  claimExtraMoves,
  clearDemo,
  extraMovesClaimed,
  loadProgress,
  loadSession,
  saveProgress,
  saveSession,
  type Progress,
} from './storage.ts';
import HowToPlay from './HowToPlay.tsx';
import PlayerFeedback from '../admin/PlayerFeedback.tsx';
import Archive from './Archive.tsx';
import {
  flushAnalytics,
  recordCompletedWords,
  recordMove,
} from '../gameAnalytics.ts';

let sessionPromise: Promise<Session> | null = null;

function ensureSession(): Promise<Session> {
  const existing = loadSession();
  if (existing) return Promise.resolve(existing);

  if (!sessionPromise) {
    sessionPromise = createGuest()
        .then(session => {
          saveSession(session);
          return session;
        })
        .finally(() => {
          sessionPromise = null;
        });
  }

  return sessionPromise;
}

function replay(level: Level, swaps: number[][]): string[] {
  return swaps.reduce<string[]>(
      (letters, [a, b]) => applySwap(letters, a, b),
      [...level.start]
  );
}

function freshProgress(level: Level): Progress {
  return {
    fingerprint: fingerprint(level),
    swaps: [],
    outcome: null,
    startedAt: Date.now(),
    finishedAt: null,
    synced: false,
  };
}

function icon(name: 'close' | 'chart' | 'help' | 'archive') {
  if (name === 'close') {
    return <span aria-hidden="true">×</span>;
  }

  if (name === 'help') {
    return <span aria-hidden="true">?</span>;
  }

  if (name === 'archive') {
    return (
        <svg
            className="top-action-svg"
            viewBox="0 0 24 24"
            fill="none"
            stroke="currentColor"
            strokeWidth="1.8"
            strokeLinecap="round"
            strokeLinejoin="round"
            aria-hidden="true"
        >
          <rect x="3" y="5" width="18" height="16" rx="2" />
          <path d="M7 3v4M17 3v4M3 10h18M7 14h3M14 14h3M7 18h3" />
        </svg>
    );
  }

  return (
      <svg
          className="top-action-svg"
          viewBox="0 0 24 24"
          fill="none"
          stroke="currentColor"
          strokeWidth="1.8"
          strokeLinecap="round"
          strokeLinejoin="round"
          aria-hidden="true"
      >
        <path d="M3 21h18" />
        <rect x="4" y="13" width="4" height="7" rx="0.5" />
        <rect x="10" y="9" width="4" height="11" rx="0.5" />
        <rect x="16" y="4" width="4" height="16" rx="0.5" />
      </svg>
  );
}

function printDate(value: string): string {
  const [year, month, day] = value.split('-').map(Number);
  const date = new Date(Date.UTC(year, month - 1, day));

  return Number.isNaN(date.getTime())
      ? value
      : new Intl.DateTimeFormat('tr-TR', {
        day: 'numeric',
        month: 'long',
        year: 'numeric',
        timeZone: 'UTC',
      }).format(date);
}

type WordWave = {
  sequence: number;
  delays: Record<number, number>;
};

function completedWordWave(
    level: Level,
    before: readonly string[],
    after: readonly string[]
): Record<number, number> | null {
  const delays: Record<number, number> = {};

  const completed = level.words.filter(
      word =>
          word.cells.every(id => after[id] === level.solution[id]) &&
          !word.cells.every(id => before[id] === level.solution[id])
  );

  completed.forEach((word, wordIndex) => {
    word.cells.forEach((id, letterIndex) => {
      const delay = wordIndex * 90 + letterIndex * 85;

      delays[id] = Math.min(
          delays[id] ?? Number.POSITIVE_INFINITY,
          delay
      );
    });
  });

  return completed.length > 0 ? delays : null;
}

function Board({
                 level,
                 letters,
                 selected,
                 onCell,
                 reveal = false,
                 wave = null,
               }: {
  level: Level;
  letters: string[];
  selected: number | null;
  onCell?: (id: number) => void;
  reveal?: boolean;
  wave?: WordWave | null;
}) {
  const states = computeStates(level, letters);
  const occupied = new Set(
      level.cells.map(cell => `${cell.x}:${cell.y}`)
  );

  return (
      <div className="board-wrap">
        <div
            className="board"
            role="group"
            aria-label="Harf bulmacası"
            style={
              {
                '--cols': level.cols,
                '--rows': level.rows,
              } as React.CSSProperties
            }
        >
          {Array.from(
              { length: level.cols * level.rows },
              (_, index) => {
                const x = index % level.cols;
                const y = Math.floor(index / level.cols);

                return occupied.has(`${x}:${y}`) ? null : (
                    <span
                        key={`slot-${index}`}
                        className="print-empty-slot"
                        style={{
                          gridColumn: x + 1,
                          gridRow: y + 1,
                        }}
                        aria-hidden="true"
                    />
                );
              }
          )}

          {level.cells.map(cell => {
            const state = states[cell.id];
            const waveDelay = wave?.delays[cell.id];
            const waveActive = waveDelay !== undefined;
            const locked =
                state === 'IN_PLACE' || reveal || !onCell;

            const label =
                `${cell.y + 1}. satır ${cell.x + 1}. sütun, ` +
                `${letters[cell.id]}, ` +
                (state === 'IN_PLACE'
                    ? 'yerinde'
                    : state === 'IN_WORD'
                        ? 'kelimede'
                        : 'başka yerde');

            return (
                <button
                    key={
                      waveActive
                          ? `${cell.id}-wave-${wave?.sequence}`
                          : cell.id
                    }
                    className={
                        `cell cell--${state.toLowerCase()} ` +
                        `${selected === cell.id ? 'cell--selected' : ''} ` +
                        `${waveActive ? 'cell--word-wave' : ''}`
                    }
                    style={
                      {
                        gridColumn: cell.x + 1,
                        gridRow: cell.y + 1,
                        '--word-wave-delay': `${waveDelay ?? 0}ms`,
                      } as React.CSSProperties
                    }
                    type="button"
                    disabled={locked}
                    onClick={() => onCell?.(cell.id)}
                    aria-label={label}
                    aria-pressed={selected === cell.id}
                >
              <span className="cell-letter">
                {letters[cell.id]}
              </span>

                  <span
                      className="cell-marker"
                      aria-hidden="true"
                  >
                {state === 'IN_PLACE'
                    ? '✓'
                    : state === 'IN_WORD'
                        ? '='
                        : '·'}
              </span>
                </button>
            );
          })}
        </div>
      </div>
  );
}

export default function App() {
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
  const [showHelp, setShowHelp] = useState(true);
  const [showStats, setShowStats] = useState(false);
  const [showArchive, setShowArchive] = useState(false);
  const [archiveSession, setArchiveSession] =
      useState<Session | null>(null);
  const [archiveError, setArchiveError] = useState('');
  const [requestedDate, setRequestedDate] =
      useState<string | undefined>();
  const [todayDate, setTodayDate] = useState('');
  const [showRating, setShowRating] = useState(false);
  const [showComment, setShowComment] = useState(false);
  const [feedbackSession, setFeedbackSession] =
      useState<Session | null>(null);

  const closeComment = useCallback(
      () => setShowComment(false),
      []
  );
  const closeRating = useCallback(
      () => setShowRating(false),
      []
  );
  const closeArchive = useCallback(
      () => setShowArchive(false),
      []
  );

  const [summary, setSummary] =
      useState<Summary | null>(null);
  const [retryStats, setRetryStats] =
      useState<RetryStats | null>(null);
  const [syncing, setSyncing] = useState(false);
  const [syncError, setSyncError] = useState('');
  const [wordWave, setWordWave] =
      useState<WordWave | null>(null);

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
              saved.extraMoves ?? 0
          )
          : await submitResult(
              day,
              session,
              saved.swaps,
              saved.outcome,
              duration,
              saved.extraMoves ?? 0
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
        void flushAnalytics(session);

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

  async function boot(date?: string) {
    setLoading(true);
    setError('');
    setRequestedDate(date);
    setSelected(null);
    setShowRating(false);
    setShowComment(false);
    setWordWave(null);

    try {
      const day = parseLevel(
          isDemo
              ? demoLevel
              : await (date
                  ? getLevelByDate(date)
                  : getLevel())
      );

      const saved =
          loadProgress(day) || freshProgress(day);

      if (!isDemo) {
        const session = await ensureSession();

        if (!saved.retryNumber) {
          await startGame(day, session);
        }

        setArchiveSession(session);

        if (saved.outcome && saved.synced && saved.verified === true) {
          void flushAnalytics(session);
        }      }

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
    if (isDemo || !level) return;

    const onOnline = () => {
      const saved = loadProgress(level);
      const session = loadSession();

      if (
          session &&
          saved?.outcome &&
          saved.synced &&
          saved.verified === true
      ) {
        void flushAnalytics(session);
      }
    };

    window.addEventListener('online', onOnline);

    return () => {
      window.removeEventListener('online', onOnline);
    };
  }, [level]);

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

    const solved = isSolved(level, nextLetters);
    const budgetExhausted = swaps.length ===
        level.budget + (progress.extraMoves ?? 0);
    const offerPending = !solved && budgetExhausted &&
        !progress.extraMoves &&
        !extraMovesClaimed(level, isDemo ? 'demo' : loadSession()?.userId ?? 'guest');
    const outcome: Outcome | null = solved
        ? progress.extraMoves ? 'SOLVED_EXTRA' : 'SOLVED'
        : budgetExhausted && !offerPending ? 'LOST' : null;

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

    if (!isDemo) {
      recordMove(
          level,
          loadSession(),
          progress.retryNumber ?? 0,
          swaps.length,
          selected,
          id,
          progress.startedAt
      );
      const completedWordIds = level.words
          .filter(
              word =>
                  word.cells.every(
                      index =>
                          nextLetters[index] ===
                          level.solution[index]
                  ) &&
                  !word.cells.every(
                      index =>
                          letters[index] ===
                          level.solution[index]
                  )
          )
          .map(word => word.id);

      recordCompletedWords(
          level,
          loadSession(),
          progress.retryNumber ?? 0,
          swaps.length,
          completedWordIds
      );
    }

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

  function acceptExtraMoves() {
    if (!level || !progress?.offerPending) return;
    claimExtraMoves(level, isDemo ? 'demo' : loadSession()?.userId ?? 'guest');
    const next: Progress = { ...progress, extraMoves: 3, offerPending: false };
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
        progress.outcome !== 'LOST' ||
        !progress.synced ||
        !progress.verified ||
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

  async function openFeedback(
      kind: 'rating' | 'comment'
  ) {
    try {
      const session = await ensureSession();
      setFeedbackSession(session);

      if (kind === 'rating') {
        setShowRating(true);
      } else {
        setShowComment(true);
      }
    } catch {
      setSyncError(
          'Oturum açılamadı. Bağlantını kontrol edip tekrar dene.'
      );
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

  function chooseArchive(date: string) {
    closeArchive();

    if (level?.date !== date) {
      void boot(date);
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

  return (
      <div
          className="app-shell print-game"
          onClick={event => {
            if (
                event.target === event.currentTarget &&
                selected !== null
            ) {
              setSelected(null);
            }
          }}
      >
        <div
            className="paper-texture"
            aria-hidden="true"
        />

        <header className="topbar">
          <div className="brand">
          <span
              className="brand-mark"
              aria-hidden="true"
          >
            <i />
            <i />
            <i />
            <i />
          </span>

            <span>
            orbit
            <span className="brand-period">
              .
            </span>
          </span>
          </div>

          <div className="top-actions">
            {!isDemo && (
                <button
                    className="icon-button top-action-button"
                    type="button"
                    aria-label="Oyun arşivi"
                    title="Oyun arşivi"
                    onClick={() => void openArchive()}
                >
                  {icon('archive')}
                  <span className="top-action-label">
                Arşiv
              </span>
                </button>
            )}

            <button
                className="icon-button top-action-button top-action-help"
                type="button"
                aria-label="Nasıl oynanır?"
                title="Nasıl oynanır?"
                onClick={() => setShowHelp(true)}
            >
              {icon('help')}
              <span className="top-action-label">
              Nasıl oynanır
            </span>
            </button>

            <button
                className="icon-button top-action-button"
                type="button"
                aria-label="İstatistikler"
                title="İstatistikler"
                onClick={() => void openStats()}
            >
              {icon('chart')}
              <span className="top-action-label">
              İstatistikler
            </span>
            </button>
          </div>
        </header>

        <main className="game-layout">
          {loading ? (
              <div className="center-message">
                <span className="spinner" />
                Bulmaca yükleniyor…
              </div>
          ) : error ? (
              <div className="center-message">
            <span className="message-icon">
              !
            </span>

                <h1>Bulmaca yüklenemedi</h1>
                <p>{error}</p>

                <button
                    className="primary-button"
                    onClick={() =>
                        void boot(requestedDate)
                    }
                >
                  Tekrar dene
                </button>
              </div>
          ) : level && progress ? (
              <>
                <h1 className="print-title">
                  {todayDate &&
                  level.date !== todayDate
                      ? 'Arşiv baskısı'
                      : 'Günün baskısı'}
                </h1>

                <section
                    className="print-board-area"
                    aria-label="Oyun alanı"
                >
                  <div className="print-board-frame">
                    <Board
                        level={level}
                        letters={
                          progress.outcome === 'LOST'
                              ? level.solution
                              : letters
                        }
                        selected={selected}
                        onCell={
                          progress.outcome || progress.offerPending
                              ? undefined
                              : chooseCell
                        }
                        reveal={!!progress.outcome}
                        wave={wordWave}
                    />
                  </div>

                  <div
                      className="print-roller"
                      aria-hidden="true"
                  >
                    <span />
                  </div>
                </section>

                <section
                    className="print-details"
                    aria-label="Günlük bölüm bilgileri"
                >
                  <div className="print-date">
                    {isDemo
                        ? 'Örnek baskı'
                        : printDate(level.date)}
                  </div>

                  {!isDemo &&
                      todayDate &&
                      level.date !== todayDate && (
                          <button
                              className="print-back-today"
                              type="button"
                              onClick={returnToday}
                          >
                            ← Bugüne dön
                          </button>
                      )}

                  {!progress.outcome && !progress.offerPending ? (
                      <div
                          className={
                              `print-moves ` +
                              `${
                                  movesLeft <= 3
                                      ? 'print-moves--low'
                                      : ''
                              }`
                          }
                      >
                        <strong>{movesLeft}</strong>
                        <span>hamle kaldı</span>
                      </div>
                  ) : (
                      <div className="print-moves print-moves--finished">
                        <strong>{movesLeft}</strong>
                        <span>hamle kaldı</span>
                      </div>
                  )}

                  <div
                      className="print-stamp"
                      aria-hidden="true"
                  >
                <span>
                  ORBIT
                  <br />
                  GÜNLÜK BASKI
                  <br />
                  {isDemo
                      ? 'ÖRNEK'
                      : printDate(level.date)}
                </span>
                  </div>

                  <p className="print-instruction">
                    İki harfe dokun, yerlerini değiştir.
                  </p>

                  <div
                      className="legend"
                      aria-label="Harf durumları"
                  >
                <span>
                  <i className="legend-dot legend-dot--place">
                    ✓
                  </i>{' '}
                  Yerinde
                </span>

                    <span>
                  <i className="legend-dot legend-dot--word">
                    =
                  </i>{' '}
                      Kelimede
                </span>

                    <span>
                  <i className="legend-dot legend-dot--else">
                    ·
                  </i>{' '}
                      Başka yerde
                </span>
                  </div>

                  {!progress.outcome ? (
                      <p
                          className="status-line"
                          aria-live="polite"
                      >
                        {notice}
                      </p>
                  ) : (
                      <div className="result-panel">
                  <span
                      className="result-symbol"
                      aria-hidden="true"
                  >
                    {progress.outcome === 'LOST'
                        ? '×'
                        : '✓'}
                  </span>

                        <h2>
                          {progress.outcome === 'LOST'
                              ? 'Bu sefer olmadı'
                              : 'Baskı tamamlandı!'}
                        </h2>

                        <p>
                          {progress.outcome === 'LOST'
                              ? 'Hamleler bitti. Yukarıda çözümü görebilirsin.'
                              : progress.outcome === 'SOLVED_EXTRA'
                                  ? `${progress.swaps.length} hamlede ek hakla çözdün · puan 0`
                                  : `${progress.swaps.length} hamlede çözdün · ${movesLeft} hamle kaldı`}
                        </p>

                        <p className="par-note">
                          En kısa çözüm: {level.par}{' '}
                          hamle
                        </p>

                        {!isDemo && (
                            <p
                                className={
                                    `sync-note ` +
                                    `${
                                        syncError
                                            ? 'sync-note--error'
                                            : ''
                                    }`
                                }
                            >
                              {syncing
                                  ? 'Sonuç gönderiliyor…'
                                  : syncError ||
                                  (progress.synced
                                      ? progress.verified ===
                                      false
                                          ? 'Sonuç doğrulanamadı; istatistiklere eklenmedi.'
                                          : 'Sonuç kaydedildi.'
                                      : 'Sonuç gönderilmeyi bekliyor.')}
                            </p>
                        )}

                        <div className="result-actions">
                          {!isDemo &&
                              progress.outcome ===
                              'LOST' &&
                              progress.synced &&
                              progress.verified ===
                              true && (
                                  <button
                                      className="primary-button"
                                      disabled={syncing}
                                      onClick={() =>
                                          void retryPuzzle()
                                      }
                                  >
                                    Tekrar dene
                                  </button>
                              )}

                          {isDemo ? (
                              <button
                                  className="primary-button"
                                  onClick={resetDemo}
                              >
                                Yeniden oyna
                              </button>
                          ) : (
                              !progress.synced && (
                                  <button
                                      className="primary-button"
                                      disabled={syncing}
                                      onClick={() =>
                                          void syncResult(
                                              level,
                                              progress
                                          )
                                      }
                                  >
                                    Tekrar gönder
                                  </button>
                              )
                          )}

                          <button
                              className="secondary-button"
                              onClick={() =>
                                  void openStats()
                              }
                          >
                            İstatistikler
                          </button>
                        </div>
                      </div>
                  )}

                  {!isDemo &&
                      progress.outcome &&
                      progress.synced &&
                      progress.verified === true && (
                          <div className="print-feedback-actions">
                            <button
                                className="print-comment-button"
                                type="button"
                                onClick={() =>
                                    void openFeedback(
                                        'rating'
                                    )
                                }
                            >
                              Oyunu değerlendir
                            </button>

                            <button
                                className="print-comment-button"
                                type="button"
                                onClick={() =>
                                    void openFeedback(
                                        'comment'
                                    )
                                }
                            >
                      <span aria-hidden="true">
                        ▢
                      </span>{' '}
                              Yorum yaz
                            </button>
                          </div>
                      )}
                </section>

                {isDemo && (
                    <p className="demo-note">
                      Bu bir arayüz önizlemesi. Kendi
                      bilgisayarında backend adresini
                      tanımlayınca günlük bölüm açılır.
                    </p>
                )}
              </>
          ) : null}
        </main>

        {level && progress?.offerPending && (
            <div className="modal-backdrop reward-backdrop">
              <section className="modal reward-modal" role="dialog" aria-modal="true"
                  aria-labelledby="reward-title" aria-describedby="reward-description">
                <div className="reward-icon" aria-hidden="true">+3</div>
                <span className="reward-eyebrow">HAMLE HAKKI BİTTİ</span>
                <h2 id="reward-title">Bir şans daha?</h2>
                <p id="reward-description">
                  {isDemo ? 'Örnek oyuna' : 'Bu oyuna'} 3 hamle ekleyip kaldığın yerden devam edebilirsin.
                </p>
                <button type="button" className="primary-button reward-action"
                    onClick={acceptExtraMoves} autoFocus>
                  Reklam ile +3 hamle kazan
                </button>
                <button type="button" className="secondary-button reward-action"
                    disabled aria-disabled="true" title="Premium henüz kullanılabilir değil">
                  Premium al <span className="reward-soon">Yakında</span>
                </button>
                <p className="reward-footnote">Reklam videosu henüz eklenmedi; butona basınca haklar hemen yüklenir.</p>
                <button type="button" className="reward-decline" onClick={declineExtraMoves}>
                  Şimdilik bitir
                </button>
              </section>
            </div>
        )}

        {!isDemo &&
            level &&
            progress?.outcome &&
            progress.synced &&
            progress.verified === true && (
                <PlayerFeedback
                    key={`${level.date}:${level.puzzleId}:${progress.retryNumber ?? 0}`}
                    level={level}
                    session={feedbackSession}
                    retryNumber={
                        progress.retryNumber ?? 0
                    }
                    ratingOpen={showRating}
                    onCloseRating={closeRating}
                    commentOpen={showComment}
                    onCloseComment={closeComment}
                />
            )}

        {showHelp && (
            <HowToPlay onClose={closeHelp} />
        )}

        {showArchive && (
            <Archive
                session={archiveSession}
                sessionError={archiveError}
                onClose={closeArchive}
                onChoose={chooseArchive}
                onToday={returnToday}
            />
        )}

        {showStats && (
            <div
                className="modal-backdrop"
                onClick={() =>
                    setShowStats(false)
                }
            >
              <section
                  className="modal"
                  role="dialog"
                  aria-modal="true"
                  aria-labelledby="stats-title"
                  onClick={event =>
                      event.stopPropagation()
                  }
              >
                <button
                    className="modal-close"
                    aria-label="Kapat"
                    onClick={() =>
                        setShowStats(false)
                    }
                >
                  ×
                </button>

                <div className="eyebrow">
                  İSTATİSTİKLER
                </div>

                <h2 id="stats-title">
                  Oyun yolculuğun
                </h2>

                {isDemo ? (
                    <p>
                      Örnek bölüm istatistiklere
                      eklenmez. Gerçek oyun için
                      backend bağlantısını aç.
                    </p>
                ) : summary ? (
                    <div className="stat-grid">
                      <div>
                        <strong>
                          {summary.played}
                        </strong>
                        <span>Oynanan</span>
                      </div>

                      <div>
                        <strong>
                          {summary.played
                              ? Math.round(
                                  (summary.solved /
                                      summary.played) *
                                  100
                              )
                              : 0}
                          %
                        </strong>
                        <span>Çözme oranı</span>
                      </div>

                      <div>
                        <strong>
                          {summary.currentStreak}
                        </strong>
                        <span>Güncel seri</span>
                      </div>

                      <div>
                        <strong>
                          {summary.bestStreak}
                        </strong>
                        <span>En iyi seri</span>
                      </div>

                      <div>
                        <strong>
                          {retryStats?.retries ?? 0}
                        </strong>
                        <span>Tekrar sayısı</span>
                      </div>

                      <div>
                        <strong>
                          {retryStats?.successPercent ??
                              0}
                          %
                        </strong>
                        <span>Tekrar başarısı</span>
                      </div>
                    </div>
                ) : (
                    <p>
                      İstatistikler şu an alınamadı.
                      Oyuncu oturumu ve bağlantıyı
                      kontrol et.
                    </p>
                )}

                <button
                    className="primary-button wide"
                    onClick={() =>
                        setShowStats(false)
                    }
                >
                  Oyuna dön
                </button>
              </section>
            </div>
        )}
      </div>
  );
}
