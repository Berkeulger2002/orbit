import { useEffect, useState } from 'react';
import { apiBase } from '../api.ts';
import './admin-day-flow.css';
import './admin-report-split.css';

const localAdminProxy = import.meta.env.DEV
  && import.meta.env.VITE_ORBIT_ADMIN_PROXY === 'true';

type Day = {
  date: string;
  puzzleId: number;
  revision: number;
  status: string;
  templateId: string;
  cols: number;
  rows: number;
  cells: { id: number; x: number; y: number }[];
  words: { id: number; dir: 'H' | 'V'; cells: number[] }[];
  solution: string[];
  start: string[];
  par: number;
  budget: number;
};

type DailyStats = {
  started: number;
  finished: number;
  solved: number;
  solvedExtra: number;
  lost: number;
  movesLeft: Record<string, number>;
};

async function adminGet<T>(path: string, token: string): Promise<T> {
  if (!apiBase) throw Error('VITE_ORBIT_API_BASE_URL tanımlı değil.');
  let response: Response;
  try {
    response = await fetch(`${localAdminProxy ? '' : apiBase}${path}`, {
      headers: localAdminProxy ? {} : { 'X-Orbit-Admin-Token': token },
    });
  } catch {
    throw Error('Backend bağlantısı kurulamadı.');
  }
  if (!response.ok) {
    const data = await response.json().catch(() => null) as
      { message?: string; code?: string } | null;
    throw Error(data?.message || data?.code || `HTTP ${response.status}`);
  }
  return response.json() as Promise<T>;
}

export default function AdminDashboard({ token }: {
  token: string;
}) {
  const [days, setDays] = useState<Day[]>([]);
  const [date, setDate] = useState('');
  const [stats, setStats] = useState<DailyStats | null>(null);
  const [error, setError] = useState('');
  const [loading, setLoading] = useState(false);
  const [refresh, setRefresh] = useState(0);
  const canManage = localAdminProxy || !!token.trim();
  const selected = days.find(day => day.date === date);

  useEffect(() => {
    if (!canManage) {
      setDays([]);
      setStats(null);
      setDate('');
      setError('');
      return;
    }
    let cancelled = false;
    setLoading(true);
    setError('');
    adminGet<Day[]>('/api/admin/overview/days?lang=tr', token.trim())
      .then(result => {
        if (cancelled) return;
        const dated = result.filter(day => !!day.date);
        setDays(dated);
        setDate(current => dated.some(day => day.date === current)
          ? current : dated[0]?.date ?? '');
      })
      .catch(cause => {
        if (!cancelled) setError(cause instanceof Error
          ? cause.message : 'Bölümler alınamadı.');
      })
      .finally(() => { if (!cancelled) setLoading(false); });
    return () => { cancelled = true; };
  }, [canManage, token, refresh]);

  useEffect(() => {
    if (!canManage || !date) {
      setStats(null);
      return;
    }
    let cancelled = false;
    setStats(null);
    adminGet<DailyStats>(
      `/api/admin/stats?date=${encodeURIComponent(date)}&lang=tr`,
      token.trim(),
    ).then(result => {
      if (!cancelled) setStats(result);
    }).catch(cause => {
      if (!cancelled) setError(cause instanceof Error
        ? cause.message : 'İstatistikler alınamadı.');
    });
    return () => { cancelled = true; };
  }, [canManage, date, token, refresh]);

  return <section className="admin-card" aria-label="Bölümler ve günlük istatistikler">
    <div className="admin-section-head">
      <h2>Bölümler ve günlük istatistikler</h2>
      <button type="button" disabled={!canManage || loading}
        onClick={() => setRefresh(value => value + 1)}>Yenile</button>
    </div>
    {!canManage && <p role="status">Raporları görmek için admin token gir.</p>}
    {error && <p role="alert" className="admin-errors">{error}</p>}
    {loading && <p role="status">Bölümler yükleniyor…</p>}
    {canManage && <div className="admin-report-split admin-report-split--days">
      <div className="admin-report-split-list">
        <div className="admin-report-scroll admin-report-split-scroll">
          <table className="admin-report-table">
            <thead><tr><th scope="col">Tarih</th><th scope="col">Durum</th>
              <th scope="col">Bulmaca</th><th scope="col">Sürüm</th></tr></thead>
            <tbody>{days.length ? days.map(day => <tr key={`${day.date}:${day.revision}`}
              className={date === day.date ? 'admin-report-active' : ''}>
              <td><button type="button" className="admin-report-button"
                onClick={() => setDate(day.date)}>{day.date}</button></td>
              <td>{day.status}</td><td>#{day.puzzleId}</td><td>{day.revision}</td>
            </tr>) : <tr><td colSpan={4}>Bölüm bulunamadı.</td></tr>}</tbody>
          </table>
        </div>
      </div>
      <aside className="admin-report-split-detail" aria-label="Seçilen gün">
        {selected ? <>
          <h3>{selected.date} · #{selected.puzzleId}</h3>
          <p>Durum: {selected.status} · Şablon: {selected.templateId}
            {' · '}Par: {selected.par} · Hak: {selected.budget}</p>
          {Array.isArray(selected.cells) && Array.isArray(selected.solution)
            && Array.isArray(selected.words) && Array.isArray(selected.start) && <>
            <div style={{ display: 'grid',
              gridTemplateColumns: `repeat(${selected.cols}, 42px)`, gap: 4,
              justifyContent: 'center', margin: '18px 0' }} aria-label="Bölüm tahtası">
              {Array.from({ length: selected.cols * selected.rows }, (_, index) => {
                const cell = selected.cells.find(item =>
                  item.x === index % selected.cols
                  && item.y === Math.floor(index / selected.cols));
                return <span key={index} style={{ width: 42, height: 42,
                  display: 'grid', placeItems: 'center',
                  border: cell ? '1px solid #327481' : 'none',
                  background: cell ? '#e5f2f1' : 'transparent' }}>
                  {cell ? selected.solution[cell.id] : ''}
                </span>;
              })}
            </div>
            <p>Kelimeler: {selected.words.map(word =>
              word.cells.map(id => selected.solution[id]).join('')).join(' · ')}</p>
            <p>Başlangıç: {selected.start.join(' ')}</p>
          </>}
          <h3>Günlük sonuçlar</h3>
          {stats ? <>
            <p>Başlayan: {stats.started} · Biten: {stats.finished}</p>
            <p>Çözülen: {stats.solved} · Ek hamleyle: {stats.solvedExtra}
              {' · '}Kaybedilen: {stats.lost}</p>
            <p>Kalan hamle dağılımı: {Object.entries(stats.movesLeft)
              .map(([moves, count]) => `${moves}: ${count}`).join(' · ')}</p>
          </> : <p>İstatistikler yükleniyor…</p>}
        </> : <p>Görmek için bir gün seç.</p>}
      </aside>
    </div>}
  </section>;
}
