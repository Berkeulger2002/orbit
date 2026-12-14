import { useEffect, useState } from 'react';
import { apiBase } from '../api.ts';

const localAdminProxy = import.meta.env.DEV
  && import.meta.env.VITE_ORBIT_ADMIN_PROXY === 'true';
const pageSize = 20;

type MatchStatus = 'FINISHED' | 'ACTIVE';
type MatchSummary = {
  id: string;
  createdAt: string;
  status: MatchStatus;
  puzzleHash: string;
  players: { userId: string; name: string }[];
  scores: number[];
  turnsPlayed: number;
  winnerSeat: number | null;
};
type MatchPage = {
  items: MatchSummary[];
  page: number;
  pageSize: number;
  total: number;
};

function dateInIstanbul(value: string): string {
  return new Intl.DateTimeFormat('tr-TR', {
    timeZone: 'Europe/Istanbul', dateStyle: 'short', timeStyle: 'short',
  }).format(new Date(value));
}

export default function AdminBattleMatches({ token }: { token: string }) {
  const [status, setStatus] = useState<MatchStatus>('FINISHED');
  const [page, setPage] = useState(0);
  const [result, setResult] = useState<MatchPage | null>(null);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState('');
  const [refresh, setRefresh] = useState(0);
  const canManage = localAdminProxy || !!token.trim();

  useEffect(() => {
    if (!canManage) {
      setResult(null);
      setError('');
      setLoading(false);
      return;
    }
    if (!localAdminProxy && !apiBase) {
      setError('VITE_ORBIT_API_BASE_URL tanımlı değil.');
      setLoading(false);
      return;
    }
    const controller = new AbortController();
    setLoading(true);
    setError('');
    setResult(null);
    fetch(`${localAdminProxy ? '' : apiBase}/api/admin/battle/matches?status=${status}&page=${page}`, {
      headers: localAdminProxy ? {} : { 'X-Orbit-Admin-Token': token.trim() },
      signal: controller.signal,
    }).then(async response => {
      if (!response.ok) {
        const problem = await response.json().catch(() => null) as
          { detail?: string; message?: string; code?: string } | null;
        throw new Error(problem?.detail || problem?.message || problem?.code
          || `Maçlar alınamadı (HTTP ${response.status}).`);
      }
      return response.json() as Promise<MatchPage>;
    }).then(setResult).catch(cause => {
      if (!controller.signal.aborted) setError(cause instanceof Error
        ? cause.message : 'Maçlar alınamadı.');
    }).finally(() => {
      if (!controller.signal.aborted) setLoading(false);
    });
    return () => controller.abort();
  }, [canManage, token, status, page, refresh]);

  return <section className="admin-card" aria-label="Multiplayer maçları">
    <div className="admin-section-head">
      <h2>Multiplayer maçları</h2>
      <button type="button" className="admin-report-button"
        disabled={!canManage || loading}
        onClick={() => setRefresh(value => value + 1)}>Yenile</button>
    </div>
    <div className="admin-battle-match-controls">
      <label>Durum <select value={status} onChange={event => {
        setStatus(event.target.value as MatchStatus);
        setPage(0);
      }}>
        <option value="FINISHED">Biten maçlar</option>
        <option value="ACTIVE">Süren maçlar</option>
      </select></label>
      {result && <span>Toplam {result.total} maç</span>}
    </div>
    {!canManage && <p role="status">Maçları görmek için admin token gir.</p>}
    {error && <p role="alert" className="admin-errors">{error}</p>}
    {loading && <p role="status">Maçlar yükleniyor…</p>}
    {result && <>
      <div className="admin-report-scroll">
        <table className="admin-report-table">
          <thead><tr><th scope="col">Başlangıç</th><th scope="col">Oyuncular</th>
            <th scope="col">Puan</th><th scope="col">Sonuç</th>
            <th scope="col">Hamle</th><th scope="col">Bölüm</th></tr></thead>
          <tbody>{result.items.length ? result.items.map(match => <tr key={match.id}>
            <td>{dateInIstanbul(match.createdAt)}</td>
            <td>{match.players.map(player => player.name).join(' · ')}</td>
            <td>{match.scores.join(' – ')}</td>
            <td>{match.status === 'ACTIVE' ? 'Sürüyor'
              : match.winnerSeat == null ? 'Berabere'
                : `${match.players[match.winnerSeat]?.name ?? 'Oyuncu'} kazandı`}</td>
            <td>{match.turnsPlayed}</td>
            <td><code title={match.puzzleHash}>{match.puzzleHash.slice(0, 10)}</code></td>
          </tr>) : <tr><td colSpan={6}>Bu durumda maç yok.</td></tr>}</tbody>
        </table>
      </div>
      <div className="admin-report-pages">
        <button type="button" className="admin-report-button" disabled={page === 0}
          onClick={() => setPage(value => value - 1)}>Önceki</button>
        <span>Sayfa {page + 1} / {Math.max(1, Math.ceil(result.total / pageSize))}</span>
        <button type="button" className="admin-report-button"
          disabled={(page + 1) * pageSize >= result.total}
          onClick={() => setPage(value => value + 1)}>Sonraki</button>
      </div>
    </>}
  </section>;
}
