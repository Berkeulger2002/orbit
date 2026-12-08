import { isDemo, type RetryStats, type Summary } from '../../api.ts';

export default function StatsScreen({ summary, retryStats, onClose }: {
  summary: Summary | null;
  retryStats: RetryStats | null;
  onClose: () => void;
}) {
  return (
            <div
                className="modal-backdrop"
                onClick={() =>
                    onClose()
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
                        onClose()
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
                        onClose()
                    }
                >
                  Oyuna dön
                </button>
              </section>
            </div>
  );
}
