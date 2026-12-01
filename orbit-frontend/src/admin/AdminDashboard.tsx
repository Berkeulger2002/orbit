import { useEffect, useState } from 'react';
import { apiBase } from '../api.ts';
import './admin-day-flow.css';
import './admin-move-groups.css';
import './admin-report-split.css';
import './admin-player-design.css';

const localAdminProxy = import.meta.env.DEV && import.meta.env.VITE_ORBIT_ADMIN_PROXY === 'true';

type Day = {
  date: string; langCode: string; puzzleId: number; revision: number; status: string;
  templateId: string; cols: number; rows: number;
  cells: { id: number; x: number; y: number }[];
  words: { id: number; dir: 'H' | 'V'; cells: number[] }[];
  solution: string[]; start: string[]; par: number; budget: number;
};
type Player = { position: number; userId: string; played: number; solved: number;
  currentStreak: number; bestStreak: number };
type Attempt = { rank: number | null; userId: string; status: string;
  verified: boolean; reason: string; movesLeft: number | null; durationSec: number | null };
type Feedback = { id: string; userId: string; date: string; puzzleId: number;
  message: string; status: string; createdAt: string };
type PlayerPage = { players: Player[]; total: number; page: number; size: number };
type FeedbackPage = { items: Feedback[]; total: number; page: number; size: number };
type GameFeedback = { userId: string; date: string; puzzleId: number;
  rating: 'GOOD' | 'BAD'; tags: string[] };
type DailyFeedback = { date: string; good: number; bad: number;
  tagCounts: Record<string, number>; items: GameFeedback[] };
type ScoreRow = { userId: string; puzzleId: number; retryNumber: number;
  excitement: number; difficulty: number; updatedAt: string };
type DailyScores = { date: string; responses: number;
  averageExcitement: number | null; averageDifficulty: number | null;
  excitementCounts: Record<string, number>; scores: ScoreRow[];
  starts: number; finished: number; incompleteStarts: number;
  measuredMoves: number; averageMoveMs: number | null; slowMoves: number;
  moves: MoveRow[] };
type MoveRow = { userId: string; puzzleId: number; retryNumber: number;
  moveIndex: number; elapsedMs: number; occurredAt: string };
type ScorePage = { items: ScoreRow[]; total: number; page: number; size: number };
type MovePage = { items: MoveRow[]; total: number; page: number; size: number };
type PlayerMoveGroup = {
  userId: string; puzzleId: number; retryNumber: number;
  moves: MoveRow[]; averageMs: number;
};

function groupPlayerMoves(rows: MoveRow[]): PlayerMoveGroup[] {
  const byAttempt = new Map<string, Omit<PlayerMoveGroup, 'averageMs'>>();
  for (const row of rows) {
    const key = JSON.stringify([row.userId, row.puzzleId, row.retryNumber]);
    let group = byAttempt.get(key);
    if (!group) {
      group = { userId: row.userId, puzzleId: row.puzzleId,
        retryNumber: row.retryNumber, moves: [] };
      byAttempt.set(key, group);
    }
    group.moves.push(row);
  }
  return Array.from(byAttempt.values(), group => ({
    ...group,
    moves: group.moves.sort((a, b) => a.moveIndex - b.moveIndex),
    averageMs: group.moves.reduce((total, move) => total + move.elapsedMs, 0)
      / group.moves.length,
  }));
}

const tagLabels: Record<string, string> = {
  INTERESTING: 'İlginç', INFORMATIVE: 'Bilgilendirici', FLUENT: 'Akıcı',
  EDUCATIONAL: 'Öğretici', FUN: 'Eğlenceli', EASY: 'Kolay',
  CONFUSING: 'Kafa karıştırıcı', BORING: 'Sıkıcı', HARD: 'Zor',
};
type PlayerAttempt = { date: string; status: string; verified: boolean | null;
  movesLeft: number; durationSec: number };
type PlayerAttemptsPage = { items: PlayerAttempt[]; total: number };

async function adminGet<T>(path: string, token: string, method = 'GET', body?: unknown): Promise<T> {
  if (!apiBase) throw Error('VITE_ORBIT_API_BASE_URL tanımlı değil.');
  let response: Response;
  try {
    response = await fetch(`${localAdminProxy ? '' : apiBase}${path}`, {
      method, headers: { ...(localAdminProxy ? {} : { 'X-Orbit-Admin-Token': token }),
        ...(body === undefined ? {} : { 'Content-Type': 'application/json' }) },
      body: body === undefined ? undefined : JSON.stringify(body),
    });
  } catch { throw Error('Backend bağlantısı kurulamadı.'); }
  if (!response.ok) {
    const data = await response.json().catch(() => null) as { message?: string; code?: string } | null;
    throw Error(data?.message || data?.code || `HTTP ${response.status}`);
  }
  return response.status === 204 ? undefined as T : await response.json() as T;
}

const box: React.CSSProperties = { padding: 14, border: '1px solid #d9e5e6',
  borderRadius: 10, background: '#fff', margin: '9px 0', overflowWrap: 'anywhere' };
const muted: React.CSSProperties = { color: '#607b86', fontSize: '.88rem' };
const ratingLabel = (rating: GameFeedback['rating']) =>
    rating === 'GOOD' ? '👍 İyiydi' : '👎 Olmamış';
const tagList = (tags: string[]) =>
    tags.map(tag => tagLabels[tag] || tag).join(', ') || 'Gerekçe seçilmedi';
const tagSummary = (counts: Record<string, number>) =>
    Object.entries(counts).map(([tag, count]) => `${tagLabels[tag] || tag}: ${count}`).join(' · ')
    || 'Henüz seçilmedi';

export default function AdminDashboard({ token, onTokenChange }: {
  token: string; onTokenChange: (value: string) => void;
}) {
  const [tab, setTab] = useState<'days' | 'players' | 'feedback'>('days');
  const [days, setDays] = useState<Day[]>([]);
  const [players, setPlayers] = useState<Player[]>([]);
  const [feedback, setFeedback] = useState<Feedback[]>([]);
  const [attempts, setAttempts] = useState<Attempt[]>([]);
  const [gameFeedback, setGameFeedback] = useState<DailyFeedback | null>(null);
  const [date, setDate] = useState('');
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);
  const [playerPage, setPlayerTotalPage] = useState(0);
  const [playerTotal, setPlayerTotal] = useState(0);
  const [feedbackPage, setFeedbackPage] = useState(0);
  const [feedbackTotal, setFeedbackTotal] = useState(0);
  const [feedbackStatus, setFeedbackStatus] = useState<'NEW' | 'ALL'>('NEW');
  const [feedbackDate, setFeedbackDate] = useState(() => new Intl.DateTimeFormat('en-CA', {
    timeZone: 'Europe/Istanbul', year: 'numeric', month: '2-digit', day: '2-digit',
  }).format(new Date()));
  const [dailyVotes, setDailyVotes] = useState<DailyFeedback | null>(null);
  const [dailyScores, setDailyScores] = useState<DailyScores | null>(null);
  const [scorePage, setScorePage] = useState<ScorePage | null>(null);
  const [scorePageIndex, setScorePageIndex] = useState(0);
  const [movePage, setMovePage] = useState<MovePage | null>(null);
  const [movePageIndex, setMovePageIndex] = useState(0);
  const [moveUserInput, setMoveUserInput] = useState('');
  const [moveUserFilter, setMoveUserFilter] = useState('');
  const [detailError, setDetailError] = useState('');
  const [detailRefresh, setDetailRefresh] = useState(0);
  const [selectedPlayer, setSelectedPlayer] = useState('');
  const [playerAttempts, setPlayerAttempts] = useState<PlayerAttempt[]>([]);
  const [playerAttemptsTotal, setPlayerAttemptsTotal] = useState(0);
  const canManage = localAdminProxy || !!token.trim();
  const selected = days.find(day => day.date === date);
  const playerMoveGroups = groupPlayerMoves(movePage?.items ?? []);

  async function reload(active = tab) {
    if (!canManage) { setError('Admin token gir.'); return; }
    setBusy(true); setError('');
    try {
      if (active === 'days') {
        const result = await adminGet<Day[]>('/api/admin/overview/days?lang=tr', token.trim());
        setDays(result);
        const nextDate = result.some(item => item.date === date) ? date : result[0]?.date || '';
        setDate(nextDate);
        if (nextDate) {
          const [dayAttempts, dayFeedback] = await Promise.all([
            adminGet<Attempt[]>(`/api/admin/overview/attempts?date=${encodeURIComponent(nextDate)}`, token.trim()),
            adminGet<DailyFeedback>(`/api/admin/game-feedback?date=${encodeURIComponent(nextDate)}`, token.trim()),
          ]);
          setAttempts(dayAttempts); setGameFeedback(dayFeedback);
        } else { setAttempts([]); setGameFeedback(null); }
      } else if (active === 'players') {
        const page = await adminGet<PlayerPage>(
            `/api/admin/players?page=${playerPage}&size=20`, token.trim());
        setPlayers(page.players); setPlayerTotal(page.total);
      } else {
        const [page, votes, scores] = await Promise.all([
          adminGet<FeedbackPage>(
              `/api/admin/feedback?status=${feedbackStatus}&page=${feedbackPage}&size=20`, token.trim()),
          adminGet<DailyFeedback>(
              `/api/admin/game-feedback?date=${encodeURIComponent(feedbackDate)}`, token.trim()),
          adminGet<DailyScores>(
              `/api/admin/game-analytics?date=${encodeURIComponent(feedbackDate)}`, token.trim()),
        ]);
        setFeedback(page.items); setFeedbackTotal(page.total); setDailyVotes(votes);
        setDailyScores(scores);
      }
    } catch (cause) { setError(cause instanceof Error ? cause.message : 'Veriler alınamadı.'); }
    finally { setBusy(false); }
  }

  useEffect(() => {
    if (canManage) void reload(tab);
    else {
      setDays([]); setPlayers([]); setFeedback([]); setAttempts([]);
      setGameFeedback(null); setDailyVotes(null); setDailyScores(null);
      setPlayerTotal(0); setFeedbackTotal(0); setError('');
    }
  }, [token, tab, playerPage, feedbackPage, feedbackStatus, feedbackDate]);
  useEffect(() => {
    if (!date || !canManage) return;
    let cancelled = false;
    Promise.all([
      adminGet<Attempt[]>(`/api/admin/overview/attempts?date=${encodeURIComponent(date)}`, token.trim()),
      adminGet<DailyFeedback>(`/api/admin/game-feedback?date=${encodeURIComponent(date)}`, token.trim()),
    ])
        .then(([result, feedback]) => { if (!cancelled) { setAttempts(result); setGameFeedback(feedback); } })
        .catch(cause => { if (!cancelled) setError(cause instanceof Error ? cause.message : 'Gün verileri alınamadı.'); });
    return () => { cancelled = true; };
  }, [date, token]);

  useEffect(() => {
    if (!canManage || tab !== 'feedback') return;
    let cancelled = false;
    setDetailError('');
    setScorePage(null);
    setMovePage(null);
    Promise.all([
      adminGet<ScorePage>(
        `/api/admin/game-analytics/scores?date=${encodeURIComponent(feedbackDate)}&page=${scorePageIndex}&size=20`,
        token.trim()),
      adminGet<MovePage>(
        `/api/admin/game-analytics/moves?date=${encodeURIComponent(feedbackDate)}&page=${movePageIndex}&size=100&userId=${encodeURIComponent(moveUserFilter)}`,
        token.trim()),
    ]).then(([scores, moves]) => {
      if (!cancelled) { setScorePage(scores); setMovePage(moves); }
    }).catch(cause => {
      if (!cancelled) setDetailError(cause instanceof Error ? cause.message : 'Ayrıntılar alınamadı.');
    });
    return () => { cancelled = true; };
  }, [canManage, tab, token, feedbackDate, scorePageIndex, movePageIndex, moveUserFilter, detailRefresh]);

  async function review(id: string) {
    setBusy(true); setError('');
    try {
      await adminGet<Feedback>('/api/admin/feedback/review', token.trim(), 'POST', { id });
      setFeedback(current => current.map(item => item.id === id ? { ...item, status: 'REVIEWED' } : item));
    } catch (cause) { setError(cause instanceof Error ? cause.message : 'Yorum güncellenemedi.'); }
    finally { setBusy(false); }
  }

  async function showPlayer(userId: string) {
    setError(''); setSelectedPlayer(userId); setPlayerAttempts([]);
    try {
      const page = await adminGet<PlayerAttemptsPage>(
          `/api/admin/players/${encodeURIComponent(userId)}/attempts?page=0&size=50`, token.trim());
      setPlayerAttempts(page.items); setPlayerAttemptsTotal(page.total);
    } catch (cause) { setError(cause instanceof Error ? cause.message : 'Oyuncunun denemeleri alınamadı.'); }
  }

  return <section className="admin-card" aria-label="Yönetim raporları">
    <div className="admin-section-head"><h2>Oyun ve oyuncu raporları</h2>
      <button type="button" onClick={() => {
        void reload();
        setDetailRefresh(value => value + 1);
      }} disabled={busy || !canManage}>Yenile</button></div>
    {!localAdminProxy && <label className="admin-token" style={{ display: 'block', marginBottom: 14 }}>
      Admin token (raporları görmek için)
      <input type="password" autoComplete="off" value={token}
             placeholder="X-Orbit-Admin-Token" onChange={event => onTokenChange(event.target.value)} />
    </label>}
    {!canManage && <p role="status" style={muted}>
      Raporlar henüz yüklenmedi. Üstte admin token gir; sayfa yenilenince token tekrar istenir.
    </p>}
    <div style={{ display: 'flex', flexWrap: 'wrap', gap: 8, marginBottom: 18 }}>
      {([['days', 'Günlük oyunlar'], ['players', 'Oyuncu sıralaması'], ['feedback', 'Yorumlar']] as const)
          .map(([key, label]) => <button key={key} type="button" aria-pressed={tab === key}
                                         className={`admin-action ${tab !== key ? 'admin-action--secondary' : ''}`}
                                         style={{ width: 'auto', padding: '0 15px' }} onClick={() => setTab(key)}>{label}</button>)}
    </div>
    {error && <p role="alert" className="admin-errors">{error}</p>}
    {busy && <p role="status">Yükleniyor…</p>}

    {canManage && tab === 'days' && <>
      <p style={muted}>Veritabanındaki yayınlanmış ve taslak bütün günler.</p>
      <div className="admin-report-split admin-report-split--days">
        <div className="admin-report-split-list">
      <div className="admin-report-scroll admin-report-split-scroll"><table className="admin-report-table">
        <thead><tr><th scope="col">Tarih</th><th scope="col">Durum</th><th scope="col">Bulmaca</th>
          <th scope="col">Sürüm</th><th scope="col">Şablon</th><th scope="col">İşlem</th></tr></thead>
        <tbody>{days.length ? days.map(day => <tr key={day.date} className={date === day.date ? 'admin-report-active' : ''}>
          <td>{day.date}</td><td>{day.status}</td><td>#{day.puzzleId}</td>
          <td>{day.revision}</td><td>{day.templateId}</td>
          <td><button type="button" className="admin-report-button" aria-label={`${day.date} bölümünü göster`}
                      onClick={() => setDate(day.date)} disabled={date === day.date}>Görüntüle</button></td>
        </tr>) : <tr><td colSpan={6}>{busy ? 'Yükleniyor…' : 'Henüz bölüm bulunamadı.'}</td></tr>}</tbody>
      </table></div>
        </div>
        <aside className="admin-report-split-detail" aria-label="Seçilen bölümün ayrıntıları">
      {selected && <>
        <div style={box}><strong>{selected.date} · #{selected.puzzleId} · sürüm {selected.revision}</strong>
          <p style={muted}>Durum: {selected.status} · şablon: {selected.templateId} · par: {selected.par} · hak: {selected.budget}</p>
          {Array.isArray(selected.cells) && Array.isArray(selected.words) &&
          Array.isArray(selected.solution) && Array.isArray(selected.start) ? <>
          <div style={{ display: 'grid', gridTemplateColumns: `repeat(${selected.cols}, 42px)`, gap: 4,
            justifyContent: 'center', margin: '18px 0' }} aria-label="Bölüm tahtası">
            {Array.from({ length: selected.cols * selected.rows }, (_, i) => {
              const cell = selected.cells.find(c => c.x === i % selected.cols && c.y === Math.floor(i / selected.cols));
              return <div key={i} style={{ width: 42, height: 42, display: 'grid', placeItems: 'center',
                border: cell ? '1px solid #327481' : 'none', borderRadius: 6,
                background: cell ? '#e5f2f1' : 'transparent', fontWeight: 750 }}>
                {cell ? selected.solution[cell.id] : ''}</div>;
            })}
          </div>
          <p style={muted}>Kelimeler: {selected.words.map(word =>
              `${word.dir === 'H' ? 'Yatay' : 'Dikey'} ${word.cells.map(id => selected.solution[id]).join('')}`).join(' · ')}</p>
          <p style={muted}>Başlangıç: {selected.start.join(' ')}</p>
          </> : <p role="status" style={muted}>
            Tahta önizlemesi için backend'i yeniden başlatıp raporu yenile.
          </p>}
        </div>
        <h3>O günün denemeleri ({attempts.length})</h3>
        <div className="admin-day-attempt-cards">
          {attempts.length ? attempts.map((attempt, i) => <article
            className="admin-day-attempt" key={`${attempt.userId}-${i}`}>
            <div className="admin-day-attempt-top">
              <span className="admin-day-rank">{attempt.rank == null ? '—' : `#${attempt.rank}`}</span>
              <strong className="admin-day-user" title={attempt.userId}>{attempt.userId}</strong>
              <span className={`admin-day-state ${attempt.status === 'LOST'
                ? 'admin-day-state--lost' : attempt.status === 'PLAYING'
                  ? 'admin-day-state--playing' : ''}`}>{attempt.status}</span>
            </div>
            <p>{attempt.reason || (attempt.verified ? 'Doğrulandı' : '—')}</p>
            <div className="admin-day-attempt-meta">
              <span>Kalan hamle <strong>{attempt.verified && attempt.movesLeft != null
                ? attempt.movesLeft : '—'}</strong></span>
              <span>Süre <strong>{attempt.durationSec != null
                ? `${attempt.durationSec} sn` : '—'}</strong></span>
            </div>
          </article>) : <p className="admin-day-empty">Bu gün için deneme yok.</p>}
        </div>
        <h3>Oyun değerlendirmeleri</h3>
        <div className="admin-report-summary">
          <strong>👍 İyiydi: {gameFeedback?.good ?? 0} · 👎 Olmamış: {gameFeedback?.bad ?? 0}</strong>
          <span>Gerekçeler: {tagSummary(gameFeedback?.tagCounts || {})}</span>
        </div>
        <div className="admin-day-vote-cards">
          {gameFeedback?.items.length ? gameFeedback.items.map(item => <article
            className="admin-day-vote" key={`${item.date}-${item.userId}`}>
            <div className="admin-day-vote-top">
              <strong>{ratingLabel(item.rating)}</strong>
              <span title={item.userId}>{item.userId}</span>
            </div>
            <p>{tagList(item.tags)}</p>
          </article>) : <p className="admin-day-empty">Bu gün için değerlendirme yok.</p>}
        </div>
      </>}
      {!selected && <p style={muted}>Önizlemek için listeden bir bölüm seç.</p>}
        </aside>
      </div>
    </>}

    {canManage && tab === 'players' && <>
      <p style={muted}>Genel sıralama önce çözülen, sonra oynanan bölüm sayısına göre.</p>
      <div className="admin-report-split admin-report-split--players admin-player-layout">
        <div className="admin-report-split-list">
          <div className="admin-player-list-head">
            <div><span className="admin-player-eyebrow">OYUNCULAR</span>
              <h3>Genel sıralama</h3></div>
            <span className="admin-player-count">{playerTotal} oyuncu</span>
          </div>
          <div className="admin-player-list admin-report-split-scroll" aria-label="Oyuncu sıralaması">
            {players.length ? players.map(player => <button
              type="button" key={player.userId}
              className={`admin-player-item ${selectedPlayer === player.userId ? 'admin-player-item--active' : ''}`}
              aria-pressed={selectedPlayer === player.userId}
              aria-label={`${player.position}. sıradaki oyuncunun oyunlarını gör`}
              onClick={() => void showPlayer(player.userId)}>
              <span className="admin-player-rank">{player.position}</span>
              <span className="admin-player-identity" title={player.userId}>
                <strong>{player.userId.length > 19
                  ? `${player.userId.slice(0, 17)}…` : player.userId}</strong>
                <small>{player.currentStreak} günlük seri</small>
              </span>
              <span className="admin-player-item-numbers">
                <span><strong>{player.solved}</strong><small>Çözdü</small></span>
                <span><strong>{player.played}</strong><small>Oynadı</small></span>
              </span>
              <span className="admin-player-chevron" aria-hidden="true">›</span>
            </button>) : <p className="admin-player-empty">
              {busy ? 'Oyuncular yükleniyor…' : 'Oyuncu istatistiği bulunamadı.'}
            </p>}
          </div>
      <div className="admin-report-pages">
        <button type="button" className="admin-report-button" disabled={playerPage === 0}
                onClick={() => setPlayerTotalPage(p => p - 1)}>Önceki</button>
        <span>{playerPage + 1}. sayfa · toplam {playerTotal}</span>
        <button type="button" className="admin-report-button" disabled={(playerPage + 1) * 20 >= playerTotal}
                onClick={() => setPlayerTotalPage(p => p + 1)}>Sonraki</button>
      </div>
        </div>
        <aside className="admin-report-split-detail admin-player-detail" aria-label="Seçilen oyuncunun oyun geçmişi">
          {selectedPlayer ? <>
            <div className="admin-player-detail-top">
              <span className="admin-player-eyebrow">OYUNCU PROFİLİ
                {players.find(player => player.userId === selectedPlayer)?.position != null
                  ? ` · #${players.find(player => player.userId === selectedPlayer)?.position}` : ''}
              </span>
              <h3>Oyun geçmişi <span className="admin-player-count">{playerAttemptsTotal}</span></h3>
              <div className="admin-player-full-id">
                <span>Oyuncu kimliği</span><code>{selectedPlayer}</code>
              </div>
            </div>
            <div className="admin-player-stats">
              <div><strong>{players.find(player => player.userId === selectedPlayer)?.solved ?? '—'}</strong><span>Çözülen</span></div>
              <div><strong>{players.find(player => player.userId === selectedPlayer)?.played ?? '—'}</strong><span>Oynanan</span></div>
              <div><strong>{players.find(player => player.userId === selectedPlayer)?.currentStreak ?? '—'}</strong><span>Güncel seri</span></div>
              <div><strong>{players.find(player => player.userId === selectedPlayer)?.bestStreak ?? '—'}</strong><span>En iyi seri</span></div>
            </div>
            <h4 className="admin-player-history-title">Oyunlar</h4>
            <div className="admin-player-attempts">
              {playerAttempts.length ? playerAttempts.map((attempt, i) => <article
                className="admin-player-attempt" key={`${attempt.date}-${i}`}>
                <div className="admin-player-attempt-head">
                  <time dateTime={attempt.date}>{attempt.date}</time>
                  <span className={`admin-player-status ${attempt.status === 'LOST'
                    ? 'admin-player-status--lost' : attempt.status === 'PLAYING'
                      ? 'admin-player-status--playing' : 'admin-player-status--solved'}`}>
                    {attempt.status === 'PLAYING' ? 'Sürüyor'
                      : attempt.verified === false ? 'Doğrulanmadı'
                        : attempt.status === 'LOST' ? 'Kaybetti' : 'Çözdü'}
                  </span>
                </div>
                <p>{attempt.status === 'PLAYING' ? 'Başladı; bitiş nedeni kayıtta yok'
                  : attempt.verified === false ? 'Sonuç doğrulanamadı'
                    : attempt.status === 'LOST' ? 'Hamle hakkı bitti' : 'Bulmacayı çözdü'}</p>
                <div className="admin-player-attempt-meta">
                  <span>Kalan hamle <strong>{attempt.verified && attempt.status !== 'LOST'
                    ? attempt.movesLeft : '—'}</strong></span>
                  <span>Süre <strong>{attempt.durationSec != null
                    ? `${attempt.durationSec} sn` : '—'}</strong></span>
                </div>
              </article>) : <p className="admin-player-empty">Bu oyuncunun denemesi bulunamadı.</p>}
            </div>
            {playerAttemptsTotal > 50 && <p className="admin-player-note">İlk 50 deneme gösteriliyor.</p>}
          </> : <div className="admin-player-placeholder">
            <span aria-hidden="true">↗</span>
            <h3>Oyuncu ayrıntıları</h3>
            <p>Oyun geçmişini incelemek için soldaki listeden bir oyuncu seç.</p>
          </div>}
        </aside>
      </div>
    </>}

    {canManage && tab === 'feedback' && <>
      <label className="admin-token">Gün seç <input type="date" value={feedbackDate}
        onChange={event => {
          setFeedbackDate(event.target.value);
          setScorePageIndex(0);
          setMovePageIndex(0);
        }} /></label>
      {detailError && <p role="alert" className="admin-errors">{detailError}</p>}
      <h3>Heyecan ve zorluk puanları</h3>
      <div className="admin-report-summary">
        <strong>{dailyScores?.responses ?? 0} yanıt · Ortalama heyecan: {dailyScores?.averageExcitement?.toFixed(1) ?? '—'} / 5
          {' · '}Ortalama zorluk: {dailyScores?.averageDifficulty?.toFixed(1) ?? '—'} / 5</strong>
        <span>Heyecan dağılımı: {[1, 2, 3, 4, 5].map(score =>
            `${score} puan: ${dailyScores?.excitementCounts?.[score] ?? 0}`).join(' · ')}</span>
      </div>
      <div className="admin-report-scroll"><table className="admin-report-table">
        <thead><tr><th scope="col">Oyuncu</th><th scope="col">Bulmaca</th>
          <th scope="col">Deneme</th><th scope="col">Heyecan</th>
          <th scope="col">Zorluk</th><th scope="col">Son güncelleme</th></tr></thead>
        <tbody>{scorePage?.items.length ? scorePage.items.map(item =>
            <tr key={`${item.userId}-${item.puzzleId}-${item.retryNumber}`}>
              <td className="admin-report-id">{item.userId}</td>
              <td>#{item.puzzleId}</td><td>{item.retryNumber === 0 ? 'İlk oyun' : `${item.retryNumber}. tekrar`}</td>
              <td><strong>{item.excitement} / 5</strong></td><td><strong>{item.difficulty} / 5</strong></td>
              <td>{item.updatedAt ? new Date(item.updatedAt).toLocaleString('tr-TR') : '—'}</td>
            </tr>) : <tr><td colSpan={6}>{!scorePage && !detailError ? 'Yükleniyor…' : 'Bu gün için puan bulunamadı.'}</td></tr>}</tbody>
      </table></div>
      <div className="admin-report-pages">
        <button type="button" className="admin-report-button" disabled={scorePageIndex === 0}
          onClick={() => setScorePageIndex(page => page - 1)}>Önceki</button>
        <span>{scorePageIndex + 1}. sayfa · toplam {scorePage?.total ?? 0} yanıt</span>
        <button type="button" className="admin-report-button"
          disabled={!scorePage || (scorePageIndex + 1) * 20 >= scorePage.total}
          onClick={() => setScorePageIndex(page => page + 1)}>Sonraki</button>
      </div>
      <h3>Hamle ve tamamlanma sinyalleri</h3>
      <div className="admin-report-summary">
        <strong>Başlayan: {dailyScores?.starts ?? 0} · Biten: {dailyScores?.finished ?? 0}
          {' · '}Tamamlanmayan / doğrulanmayan: {dailyScores?.incompleteStarts ?? 0}</strong>
        <span>Ölçülen hamle: {dailyScores?.measuredMoves ?? 0}
          {' · '}Ortalama bekleme: {dailyScores?.averageMoveMs == null
            ? '—' : `${(dailyScores.averageMoveMs / 1000).toFixed(1)} sn`}
          {' · '}20 saniye üzeri hamle: {dailyScores?.slowMoves ?? 0}</span>
      </div>
      <p style={muted}>Tamamlanmayan denemeler bırakma için yaklaşık sinyaldir; bugün hâlâ oynayanlar da bu sayıya dahildir.
        Hamle bekleme süresi sekmenin arka planda kaldığı zamanı da içerebilir.</p>
      <div className="admin-report-pages">
        <label>Oyuncu kimliğine göre filtrele{' '}
          <input value={moveUserInput} onChange={event => setMoveUserInput(event.target.value)}
            placeholder="Oyuncu kimliği" />
        </label>
        <button type="button" className="admin-report-button" onClick={() => {
          setMovePageIndex(0);
          setMoveUserFilter(moveUserInput.trim());
          setDetailRefresh(value => value + 1);
        }}>Göster</button>
        {moveUserFilter && <button type="button" className="admin-report-button" onClick={() => {
          setMoveUserInput('');
          setMoveUserFilter('');
          setMovePageIndex(0);
        }}>Filtreyi temizle</button>}
      </div>
      <p style={muted}>Hamle grupları bu sayfadaki kayıtları gösterir; daha eski hamleler için sonraki sayfaya geç.</p>
      <div className="admin-move-groups" aria-label="Oyuncuların hamle süreleri">
        {playerMoveGroups.length ?
          playerMoveGroups.map(group =>
            <details className="admin-move-group"
              key={`${group.userId}-${group.puzzleId}-${group.retryNumber}`}
              open={playerMoveGroups.length === 1}>
              <summary>
                <span className="admin-move-group-person">
                  <span className="admin-move-avatar" aria-hidden="true">{group.userId.slice(0, 1).toUpperCase()}</span>
                  <span><strong title={group.userId}>{group.userId}</strong>
                    <small>Bulmaca #{group.puzzleId} · {group.retryNumber === 0
                      ? 'İlk oyun' : `${group.retryNumber}. tekrar`}</small></span>
                </span>
                <span className="admin-move-group-stats">
                  <span><b>{group.moves.length}</b><small>bu sayfada</small></span>
                  <span><b>{(group.averageMs / 1000).toFixed(1)} sn</b><small>sayfa ortalaması</small></span>
                </span>
                <span className="admin-move-chevron" aria-hidden="true">⌄</span>
              </summary>
              <ol className="admin-move-timings">
                {group.moves.map(move => <li key={move.moveIndex}>
                  <span>Hamle #{move.moveIndex}</span>
                  <strong>{(move.elapsedMs / 1000).toFixed(1)} sn</strong>
                </li>)}
              </ol>
            </details>) :
          <p className="admin-move-empty">{!movePage && !detailError ? 'Yükleniyor…'
            : 'Bu gün veya seçilen oyuncu için ölçülmüş hamle yok.'}</p>}
      </div>
      <div className="admin-report-pages">
        <button type="button" className="admin-report-button" disabled={movePageIndex === 0}
          onClick={() => setMovePageIndex(page => page - 1)}>Önceki</button>
        <span>{movePageIndex + 1}. sayfa · toplam {movePage?.total ?? 0} hamle</span>
        <button type="button" className="admin-report-button"
          disabled={!movePage || (movePageIndex + 1) * 100 >= movePage.total}
          onClick={() => setMovePageIndex(page => page + 1)}>Sonraki</button>
      </div>
      <h3>Beğeni ve gerekçeler</h3>
      <div className="admin-report-summary">
        <strong>👍 İyiydi: {dailyVotes?.good ?? 0} · 👎 Olmamış: {dailyVotes?.bad ?? 0}</strong>
        <span>Gerekçeler: {tagSummary(dailyVotes?.tagCounts || {})}</span>
      </div>
      <div className="admin-report-scroll"><table className="admin-report-table">
        <thead><tr><th scope="col">Oyuncu</th><th scope="col">Değerlendirme</th>
          <th scope="col">Gerekçeler</th></tr></thead>
        <tbody>{dailyVotes?.items.length ? dailyVotes.items.map(item =>
                <tr key={`${item.date}-${item.userId}`}><td className="admin-report-id">{item.userId}</td>
                  <td>{ratingLabel(item.rating)}</td><td>{tagList(item.tags)}</td></tr>)
            : <tr><td colSpan={3}>Bu gün için değerlendirme yok.</td></tr>}</tbody>
      </table></div>
      <h3>Yazılı yorumlar</h3>
      <label className="admin-token">Durum <select value={feedbackStatus} onChange={e => {
        setFeedbackPage(0); setFeedbackStatus(e.target.value as 'NEW' | 'ALL');
      }}><option value="NEW">Yeni</option><option value="ALL">Tümü</option></select></label>
      <div className="admin-report-scroll"><table className="admin-report-table">
        <thead><tr><th scope="col">Tarih</th><th scope="col">Oyun</th>
          <th scope="col">Oyuncu</th><th scope="col">Yorum</th><th scope="col">Durum</th>
          <th scope="col">İşlem</th></tr></thead>
        <tbody>{feedback.length ? feedback.map(item => <tr key={item.id}>
          <td>{item.date}</td><td>#{item.puzzleId}</td><td className="admin-report-id">{item.userId}</td>
          <td className="admin-report-message">{item.message}</td><td>{item.status || 'NEW'}</td>
          <td>{item.status === 'NEW' ? <button type="button" className="admin-report-button"
                                               disabled={busy} onClick={() => void review(item.id)}>İncelendi</button> : '—'}</td>
        </tr>) : <tr><td colSpan={6}>{busy ? 'Yükleniyor…' : 'Henüz yorum bulunamadı.'}</td></tr>}</tbody>
      </table></div>
      <div className="admin-report-pages">
        <button type="button" className="admin-report-button" disabled={feedbackPage === 0}
                onClick={() => setFeedbackPage(p => p - 1)}>Önceki</button>
        <span>{feedbackPage + 1}. sayfa · toplam {feedbackTotal}</span>
        <button type="button" className="admin-report-button" disabled={(feedbackPage + 1) * 20 >= feedbackTotal}
                onClick={() => setFeedbackPage(p => p + 1)}>Sonraki</button>
      </div>
    </>}
  </section>;
}
