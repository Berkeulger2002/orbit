import { isDemo } from '../../api.ts';
import Board from '../components/Board.tsx';
import { printDate } from '../gameFlow.ts';
import type { useGameController } from '../hooks/useGameController.ts';

export default function GameScreen({ game }: {
  game: ReturnType<typeof useGameController>;
}) {
  const {
    loading, error, boot, requestedDate, level, progress,
    todayDate, letters, selected, chooseCell, wordWave,
    returnToday, movesLeft, notice, syncError, syncing,
    retryPuzzle, syncResult, openStats, resetDemo,
  } = game;
  return (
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
                              progress.outcome &&
                              progress.synced && (
                                  <button
                                      className="primary-button"
                                      disabled={syncing}
                                      onClick={() =>
                                          void retryPuzzle()
                                      }
                                  >
                                    Yeniden oyna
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
  );
}
