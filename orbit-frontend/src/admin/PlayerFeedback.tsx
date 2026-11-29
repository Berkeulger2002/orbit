import { useEffect, useRef, useState } from 'react';
import { createPortal } from 'react-dom';
import { apiBase, type Session } from '../api.ts';
import type { Level } from '../game/game.ts';
import {
  getExcitement,
  saveExcitement,
} from '../gameAnalytics.ts';
import './playerFeedback.css';

type Rating = 'GOOD' | 'BAD';
type Tag =
    | 'INTERESTING'
    | 'INFORMATIVE'
    | 'FLUENT'
    | 'EDUCATIONAL'
    | 'FUN'
    | 'EASY'
    | 'CONFUSING'
    | 'BORING'
    | 'HARD';

type SavedFeedback = {
  rating: Rating | null;
  tags: Tag[];
};

const tagOptions: Record<Rating, { value: Tag; label: string }[]> = {
  GOOD: [
    { value: 'INTERESTING', label: 'İlginç' },
    { value: 'INFORMATIVE', label: 'Bilgilendirici' },
    { value: 'FLUENT', label: 'Akıcı' },
    { value: 'EDUCATIONAL', label: 'Öğretici' },
    { value: 'FUN', label: 'Eğlenceli' },
    { value: 'EASY', label: 'Kolay' },
  ],
  BAD: [
    { value: 'CONFUSING', label: 'Kafa karıştırıcı' },
    { value: 'BORING', label: 'Sıkıcı' },
    { value: 'HARD', label: 'Zor' },
  ],
};

async function feedbackRequest<T>(
    path: string,
    session: Session,
    method = 'GET',
    data?: unknown
): Promise<T> {
  const response = await fetch(`${apiBase}${path}`, {
    method,
    headers: {
      Authorization: `Bearer ${session.token}`,
      ...(data === undefined ? {} : { 'Content-Type': 'application/json' }),
    },
    body: data === undefined ? undefined : JSON.stringify(data),
  });

  if (!response.ok) {
    const error = await response.json().catch(() => null) as
        { message?: string; code?: string } | null;
    throw Error(
        error?.message ||
        error?.code ||
        `İşlem başarısız (${response.status}).`
    );
  }

  if (response.status === 204) return undefined as T;

  const text = await response.text();
  return (text ? JSON.parse(text) : undefined) as T;
}

type Props = {
  level: Level;
  session: Session | null;
  retryNumber: number;
  ratingOpen: boolean;
  onCloseRating: () => void;
  commentOpen: boolean;
  onCloseComment: () => void;
};

export default function PlayerFeedback({
                                         level,
                                         session,
                                         retryNumber,
                                         ratingOpen,
                                         onCloseRating,
                                         commentOpen,
                                         onCloseComment,
                                       }: Props) {
  const [rating, setRating] = useState<Rating | null>(null);
  const [tags, setTags] = useState<Tag[]>([]);
  const [savedTags, setSavedTags] = useState<Tag[]>([]);
  const [comment, setComment] = useState('');
  const [commentSent, setCommentSent] = useState(false);
  const [busy, setBusy] = useState(false);
  const [loading, setLoading] = useState(true);
  const [ratingMessage, setRatingMessage] = useState('');
  const [tagsMessage, setTagsMessage] = useState('');
  const [commentMessage, setCommentMessage] = useState('');
  const [excitement, setExcitement] = useState<number | null>(null);
  const [difficulty, setDifficulty] = useState<number | null>(null);
  const [savedScore, setSavedScore] = useState<string | null>(null);
  const [scoreLoading, setScoreLoading] = useState(false);
  const [scoreBusy, setScoreBusy] = useState(false);
  const [scoreMessage, setScoreMessage] = useState('');
  const [scoreError, setScoreError] = useState(false);
  const [scoreUnavailable, setScoreUnavailable] = useState(false);
  const commentDialog = useRef<HTMLElement>(null);
  const commentInput = useRef<HTMLTextAreaElement>(null);
  const ratingDialog = useRef<HTMLElement>(null);
  const ratingBody = useRef<HTMLDivElement>(null);

  useEffect(() => {
    if (!ratingOpen) return;

    const opener =
        document.activeElement instanceof HTMLElement
            ? document.activeElement
            : null;
    const oldOverflow = document.body.style.overflow;
    document.body.style.overflow = 'hidden';
    ratingBody.current?.scrollTo(0, 0);
    ratingDialog.current
        ?.querySelector<HTMLButtonElement>('.orbit-feedback-close')
        ?.focus();

    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'Escape') onCloseRating();
      if (event.key !== 'Tab' || !ratingDialog.current) return;

      const controls = Array.from(
          ratingDialog.current.querySelectorAll<HTMLButtonElement>(
              'button:not(:disabled)'
          )
      );

      if (!controls.length) return;

      if (event.shiftKey && document.activeElement === controls[0]) {
        event.preventDefault();
        controls[controls.length - 1].focus();
      } else if (
          !event.shiftKey &&
          document.activeElement === controls[controls.length - 1]
      ) {
        event.preventDefault();
        controls[0].focus();
      }
    };

    document.addEventListener('keydown', onKeyDown);

    return () => {
      document.body.style.overflow = oldOverflow;
      document.removeEventListener('keydown', onKeyDown);
      opener?.focus();
    };
  }, [ratingOpen, onCloseRating]);

  useEffect(() => {
    if (!commentOpen) return;

    const opener =
        document.activeElement instanceof HTMLElement
            ? document.activeElement
            : null;
    const oldOverflow = document.body.style.overflow;
    document.body.style.overflow = 'hidden';

    (
        commentSent
            ? commentDialog.current?.querySelector<HTMLButtonElement>(
                '.tutorial-close'
            )
            : commentInput.current
    )?.focus();

    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'Escape') onCloseComment();
      if (event.key !== 'Tab' || !commentDialog.current) return;

      const controls = Array.from(
          commentDialog.current.querySelectorAll<HTMLElement>(
              'button:not(:disabled), textarea:not(:disabled)'
          )
      );

      if (!controls.length) return;

      if (event.shiftKey && document.activeElement === controls[0]) {
        event.preventDefault();
        controls[controls.length - 1].focus();
      } else if (
          !event.shiftKey &&
          document.activeElement === controls[controls.length - 1]
      ) {
        event.preventDefault();
        controls[0].focus();
      }
    };

    document.addEventListener('keydown', onKeyDown);

    return () => {
      document.body.style.overflow = oldOverflow;
      document.removeEventListener('keydown', onKeyDown);
      opener?.focus();
    };
  }, [commentOpen, onCloseComment]);

  useEffect(() => {
    if (!session || !apiBase) {
      setLoading(false);
      return;
    }

    let cancelled = false;
    const query = new URLSearchParams({
      userId: session.userId,
      date: level.date,
      puzzleId: String(level.puzzleId),
    });

    feedbackRequest<SavedFeedback>(
        `/api/game-feedback?${query}`,
        session
    )
        .then(saved => {
          if (!cancelled) {
            setRating(saved.rating);
            setTags(saved.tags);
            setSavedTags(saved.tags);
          }
        })
        .catch(error => {
          if (!cancelled) {
            setRatingMessage(
                error instanceof Error ? error.message : 'Oy alınamadı.'
            );
          }
        })
        .finally(() => {
          if (!cancelled) setLoading(false);
        });

    return () => {
      cancelled = true;
    };
  }, [level.date, level.puzzleId, session?.userId, session?.token]);

  useEffect(() => {
    if (!ratingOpen || !session || !apiBase) return;

    let cancelled = false;
    setScoreLoading(true);
    setScoreMessage('');
    setScoreError(false);
    setScoreUnavailable(false);

    getExcitement(level, session, retryNumber)
        .then(saved => {
          if (cancelled) return;
          setExcitement(saved.excitement);
          setDifficulty(saved.difficulty);
          setSavedScore(
              saved.excitement === null || saved.difficulty === null
                  ? null
                  : `${saved.excitement}:${saved.difficulty}`
          );
        })
        .catch(error => {
          if (!cancelled) {
            const message = error instanceof Error ? error.message : '';
            setScoreError(true);
            setScoreUnavailable(message.includes('(404)'));
            setScoreMessage(
                message.includes('(404)')
                    ? 'Puan seçebilirsin; servis bulunamadığı için şu anda kaydedilemiyor (404).'
                    : message || 'Puanların alınamadı.'
            );
          }
        })
        .finally(() => {
          if (!cancelled) setScoreLoading(false);
        });

    return () => {
      cancelled = true;
    };
  }, [ratingOpen, level, session?.userId, session?.token, retryNumber]);

  const identity = {
    userId: session?.userId,
    date: level.date,
    puzzleId: level.puzzleId,
  };

  async function saveRating(value: Rating) {
    if (!session || busy) return;

    setBusy(true);
    setRatingMessage('');
    setTagsMessage('');

    try {
      const saved = await feedbackRequest<SavedFeedback>(
          '/api/game-feedback/rating',
          session,
          'POST',
          { ...identity, rating: value }
      );

      setRating(saved.rating);
      setTags(saved.tags);
      setSavedTags(saved.tags);
      setRatingMessage(
          'Oyun değerlendirmen kaydedildi. İstersen değiştirebilirsin.'
      );
    } catch (error) {
      setRatingMessage(
          error instanceof Error ? error.message : 'Oy kaydedilemedi.'
      );
    } finally {
      setBusy(false);
    }
  }

  function toggleTag(tag: Tag) {
    setTags(current =>
        current.includes(tag)
            ? current.filter(item => item !== tag)
            : [...current, tag]
    );
    setTagsMessage('');
  }

  async function saveTags() {
    if (!session || !rating || busy) return;

    setBusy(true);
    setTagsMessage('');

    try {
      const saved = await feedbackRequest<SavedFeedback>(
          '/api/game-feedback/tags',
          session,
          'POST',
          { ...identity, tags }
      );

      setTags(saved.tags);
      setSavedTags(saved.tags);
      setTagsMessage('Gerekçelerin kaydedildi.');
    } catch (error) {
      setTagsMessage(
          error instanceof Error
              ? error.message
              : 'Gerekçeler kaydedilemedi.'
      );
    } finally {
      setBusy(false);
    }
  }

  async function saveScores() {
    if (
        !session || scoreBusy || scoreLoading || scoreUnavailable ||
        excitement === null || difficulty === null
    ) return;

    setScoreBusy(true);
    setScoreMessage('');
    setScoreError(false);

    try {
      const saved = await saveExcitement(
          level, session, retryNumber, excitement, difficulty
      );
      setExcitement(saved.excitement);
      setDifficulty(saved.difficulty);
      setSavedScore(`${saved.excitement}:${saved.difficulty}`);
      setScoreMessage('Heyecan ve zorluk puanların kaydedildi.');
    } catch (error) {
      setScoreError(true);
      setScoreMessage(
          error instanceof Error
              ? error.message
              : 'Puanların kaydedilemedi.'
      );
    } finally {
      setScoreBusy(false);
    }
  }

  async function sendComment() {
    if (
        !session ||
        busy ||
        commentSent ||
        comment.trim().length < 3
    ) return;

    setBusy(true);
    setCommentMessage('');

    try {
      await feedbackRequest<{ id: string }>(
          '/api/feedback',
          session,
          'POST',
          { ...identity, message: comment.trim() }
      );

      setCommentSent(true);
      setCommentMessage('Yorumun gönderildi. Teşekkürler.');

      requestAnimationFrame(() =>
          commentDialog.current
              ?.querySelector<HTMLButtonElement>(
                  '.orbit-comment-footer button'
              )
              ?.focus()
      );
    } catch (error) {
      setCommentMessage(
          error instanceof Error
              ? error.message
              : 'Yorum gönderilemedi.'
      );
    } finally {
      setBusy(false);
    }
  }

  return (
      <>
        {ratingOpen && createPortal(
            <div
                className="orbit-feedback-overlay"
                onMouseDown={event => {
                  if (event.target === event.currentTarget) onCloseRating();
                }}
            >
              <section
                  ref={ratingDialog}
                  className="orbit-feedback-dialog"
                  role="dialog"
                  aria-modal="true"
                  aria-labelledby="orbit-rating-title"
                  aria-describedby="orbit-rating-description"
              >
                <header className="orbit-feedback-header">
                  <span className="orbit-feedback-kicker">ORBIT / DEĞERLENDİRME</span>
                  <button
                      className="orbit-feedback-close"
                      type="button"
                      aria-label="Değerlendirmeyi kapat"
                      onClick={onCloseRating}
                  >
                    ×
                  </button>
                </header>

                <div className="orbit-feedback-body" ref={ratingBody}>
                  <div className="orbit-feedback-intro">
                    <h2 id="orbit-rating-title">Bugünkü oyun nasıldı?</h2>
                    <p id="orbit-rating-description">
                      Görüşün sonraki bölümleri daha iyi hazırlamamıza yardımcı olur.
                    </p>
                  </div>

                  <div className="orbit-feedback-section">
                    <p className="orbit-feedback-section-label">GENEL İZLENİM</p>
                    <div className="orbit-feedback-choice-grid" role="group"
                         aria-label="Oyun değerlendirmesi">
                      {([
                        ['GOOD', '👍', 'Beğendim'],
                        ['BAD', '👎', 'Geliştirilmeli'],
                      ] as const).map(([value, emoji, label]) => (
                          <button
                              key={value}
                              type="button"
                              aria-pressed={rating === value}
                              className="orbit-feedback-choice"
                              disabled={!session || busy || loading}
                              onClick={() => void saveRating(value)}
                          >
                            <span aria-hidden="true">{emoji}</span>
                            <span>{label}</span>
                          </button>
                      ))}
                    </div>
                    {ratingMessage && (
                        <p className="orbit-feedback-status" role="status">
                          {ratingMessage}
                        </p>
                    )}
                  </div>

                  {rating && (
                      <div className="orbit-feedback-section">
                        <div className="orbit-feedback-section-heading">
                          <div>
                            <p className="orbit-feedback-section-label">GEREKÇELER</p>
                            <h3>Neden böyle düşündün?</h3>
                          </div>
                          <span>Birden fazla seçebilirsin</span>
                        </div>
                        <div className="orbit-feedback-tags" role="group"
                             aria-label="Gerekçeler">
                          {tagOptions[rating].map(({ value, label }) => (
                              <button
                                  type="button"
                                  key={value}
                                  className="orbit-feedback-tag"
                                  aria-pressed={tags.includes(value)}
                                  disabled={busy}
                                  onClick={() => toggleTag(value)}
                              >
                                {label}
                              </button>
                          ))}
                        </div>
                        <div className="orbit-feedback-inline-action">
                          <button
                              className="orbit-feedback-button orbit-feedback-button--quiet"
                              type="button"
                              disabled={
                                  busy || !session ||
                                  [...tags].sort().join() ===
                                  [...savedTags].sort().join()
                              }
                              onClick={() => void saveTags()}
                          >
                            Gerekçeleri kaydet
                          </button>
                          {tagsMessage && (
                              <span className="orbit-feedback-status" role="status">
                                {tagsMessage}
                              </span>
                          )}
                        </div>
                      </div>
                  )}

                  <div className="orbit-feedback-section orbit-feedback-section--scores">
                    <p className="orbit-feedback-section-label">OYUN DENEYİMİ</p>
                    <h3>Heyecan ve zorluk</h3>
                    <p className="orbit-feedback-subtitle">
                      İki soruyu da 1 ile 5 arasında puanla.
                    </p>
                    {([
                      ['Heyecan', excitement, setExcitement],
                      ['Zorluk', difficulty, setDifficulty],
                    ] as const).map(([label, value, setValue]) => (
                        <div
                            className={`orbit-feedback-score orbit-feedback-score--${
                                label === 'Heyecan' ? 'energy' : 'challenge'
                            }`}
                            key={label}
                        >
                          <div className="orbit-feedback-score-heading">
                            <div className="orbit-feedback-score-title">
                              <span className="orbit-feedback-score-icon" aria-hidden="true">
                                {label === 'Heyecan' ? '✦' : '◆'}
                              </span>
                              <strong id={`orbit-score-${label}`}>{label}</strong>
                            </div>
                            <span>{value === null ? 'Puan seç' : `${value} / 5 seçildi`}</span>
                          </div>
                          <div className="orbit-feedback-scale" role="group"
                               aria-labelledby={`orbit-score-${label}`}>
                            {[1, 2, 3, 4, 5].map(score => (
                                <button
                                    key={score}
                                    type="button"
                                    className="orbit-feedback-scale-button"
                                    aria-pressed={value === score}
                                    aria-label={`${label}: ${score} / 5`}
                                    disabled={!session || scoreBusy || scoreLoading}
                                    onClick={() => {
                                      setValue(score);
                                      if (!scoreUnavailable) setScoreMessage('');
                                    }}
                                >
                                  {score}
                                </button>
                            ))}
                          </div>
                          <div className="orbit-feedback-scale-ends" aria-hidden="true">
                            <span>{label === 'Heyecan' ? 'Sakin' : 'Kolay'}</span>
                            <span>{label === 'Heyecan' ? 'Çok heyecanlı' : 'Çok zor'}</span>
                          </div>
                        </div>
                    ))}
                    <div className="orbit-feedback-inline-action">
                      <button
                          className="orbit-feedback-button orbit-feedback-button--quiet"
                          type="button"
                          disabled={
                              !session || scoreBusy || scoreLoading ||
                              scoreUnavailable ||
                              excitement === null || difficulty === null ||
                              savedScore === `${excitement}:${difficulty}`
                          }
                          onClick={() => void saveScores()}
                      >
                        {scoreBusy ? 'Kaydediliyor…' : 'Puanları kaydet'}
                      </button>
                    </div>
                    {scoreMessage && (
                        <p className={`orbit-feedback-status ${
                            scoreError ? 'orbit-feedback-status--notice' : ''
                        }`}
                           role="status">
                          {scoreMessage}
                        </p>
                    )}
                  </div>
                </div>

                <footer className="orbit-feedback-footer">
                  <span>Değerlendirmeni daha sonra değiştirebilirsin.</span>
                  <button
                      type="button"
                      className="orbit-feedback-button orbit-feedback-button--primary"
                      onClick={onCloseRating}
                  >
                    Oyuna dön
                  </button>
                </footer>
              </section>
            </div>,
            document.body
        )}

        {commentOpen && createPortal(
            <div
                className="modal-backdrop tutorial-backdrop orbit-comment-backdrop"
                onMouseDown={event => {
                  if (event.target === event.currentTarget) onCloseComment();
                }}
            >
              <section
                  ref={commentDialog}
                  className="tutorial orbit-comment-dialog"
                  role="dialog"
                  aria-modal="true"
                  aria-labelledby="orbit-comment-title"
                  aria-describedby="orbit-comment-description"
              >
                <header className="tutorial-header">
              <span className="tutorial-kicker">
                ORBIT / GÖRÜŞLERİN
              </span>
                  <button
                      className="tutorial-close"
                      type="button"
                      aria-label="Yorum penceresini kapat"
                      onClick={onCloseComment}
                  >
                    ×
                  </button>
                </header>

                <div className="orbit-comment-content">
                  <h2 id="orbit-comment-title">
                    Orbit’i nasıl buldun?
                  </h2>
                  <p id="orbit-comment-description">
                    Oyunu geliştirmeye devam ediyoruz.
                    Görüşlerin bize yön veriyor.
                  </p>

                  {commentSent ? (
                      <p className="orbit-comment-success" role="status">
                        Yorumun gönderildi. Teşekkürler!
                      </p>
                  ) : (
                      <>
                        <label
                            className="comment-label"
                            htmlFor="orbit-comment"
                        >
                          Yorumun
                        </label>
                        <textarea
                            ref={commentInput}
                            id="orbit-comment"
                            className="comment-input"
                            value={comment}
                            onChange={event => {
                              setComment(event.target.value);
                              setCommentMessage('');
                            }}
                            maxLength={500}
                            rows={5}
                            disabled={!session || busy}
                            placeholder="Yorumunu buraya yaz…"
                        />
                        <div className="comment-meta">
                          <span>En az 3 karakter</span>
                          <span>{comment.length}/500</span>
                        </div>
                        {commentMessage && (
                            <p role="alert" className="comment-error">
                              {commentMessage}
                            </p>
                        )}
                      </>
                  )}
                </div>

                <footer className="orbit-comment-footer">
                  {commentSent ? (
                      <button
                          className="primary-button"
                          type="button"
                          onClick={onCloseComment}
                      >
                        Oyuna dön
                      </button>
                  ) : (
                      <button
                          className="primary-button"
                          type="button"
                          disabled={
                              !session ||
                              busy ||
                              comment.trim().length < 3
                          }
                          onClick={() => void sendComment()}
                      >
                        {busy ? 'Gönderiliyor…' : 'Gönder'}
                      </button>
                  )}
                </footer>
              </section>
            </div>,
            document.body
        )}
      </>
  );
}