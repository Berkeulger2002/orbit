import { useEffect, useState } from 'react';
import { apiBase } from '../api.ts';
import './admin-words.css';

const localAdminProxy = import.meta.env.DEV
  && import.meta.env.VITE_ORBIT_ADMIN_PROXY === 'true';

type Word = {
  id: string;
  word: string;
  length: number;
  rank: number | null;
  tier: number | null;
  pos: string | null;
  status: 'ok' | 'pending' | 'blocked';
  blockReason: string | null;
  source: string;
  updatedAt: string;
};

type WordPage = {
  items: Word[];
  page: number;
  size: number;
  total: number;
  totalPages: number;
};

type WordUsage = { word: string; upcomingDates: string[]; spareCount: number };

async function adminRequest<T>(path: string, token: string,
    body?: unknown): Promise<T> {
  if (!apiBase) throw Error('VITE_ORBIT_API_BASE_URL tanımlı değil.');
  let response: Response;
  try {
    response = await fetch(`${localAdminProxy ? '' : apiBase}${path}`, {
      method: body === undefined ? 'GET' : 'POST',
      headers: {
        ...(localAdminProxy ? {} : { 'X-Orbit-Admin-Token': token }),
        ...(body === undefined ? {} : { 'Content-Type': 'application/json' }),
      },
      body: body === undefined ? undefined : JSON.stringify(body),
    });
  } catch {
    throw Error('Backend bağlantısı kurulamadı.');
  }
  if (!response.ok) {
    const error = await response.json().catch(() => null) as
      { message?: string; code?: string } | null;
    throw Error(error?.message || error?.code || `HTTP ${response.status}`);
  }
  return response.json() as Promise<T>;
}

export default function AdminWords({ token }: { token: string }) {
  const [searchInput, setSearchInput] = useState('');
  const [search, setSearch] = useState('');
  const [status, setStatus] = useState('');
  const [tier, setTier] = useState('');
  const [pageNumber, setPageNumber] = useState(0);
  const [page, setPage] = useState<WordPage | null>(null);
  const [selectedId, setSelectedId] = useState<string | null>(null);
  const [usage, setUsage] = useState<WordUsage | null>(null);
  const [reason, setReason] = useState('');
  const [refresh, setRefresh] = useState(0);
  const [loading, setLoading] = useState(false);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState('');
  const [message, setMessage] = useState('');
  const canManage = localAdminProxy || !!token.trim();
  const selected = page?.items.find(item => item.id === selectedId);

  useEffect(() => {
    if (!canManage) {
      setPage(null);
      return;
    }
    let cancelled = false;
    const params = new URLSearchParams({
      search, page: String(pageNumber), size: '20',
    });
    if (status) params.set('status', status);
    if (tier) params.set('tier', tier);
    setLoading(true);
    setError('');
    adminRequest<WordPage>(`/api/admin/words?${params}`, token.trim())
      .then(result => { if (!cancelled) setPage(result); })
      .catch(cause => { if (!cancelled) setError(cause instanceof Error
        ? cause.message : 'Kelimeler alınamadı.'); })
      .finally(() => { if (!cancelled) setLoading(false); });
    return () => { cancelled = true; };
  }, [canManage, token, search, status, tier, pageNumber, refresh]);

  useEffect(() => {
    setUsage(null);
    if (!selectedId || !canManage) return;
    let cancelled = false;
    adminRequest<WordUsage>(`/api/admin/words/${encodeURIComponent(selectedId)}/usage`,
      token.trim()).then(result => { if (!cancelled) setUsage(result); })
      .catch(cause => { if (!cancelled) setError(cause instanceof Error
        ? cause.message : 'Kelime kullanımı alınamadı.'); });
    return () => { cancelled = true; };
  }, [selectedId, canManage, token, refresh]);

  async function changeStatus(nextStatus: Word['status']) {
    if (!selected || saving) return;
    if (nextStatus === 'blocked' && !reason.trim()) {
      setError('Engelleme nedeni gerekli.');
      return;
    }
    setSaving(true);
    setError('');
    setMessage('');
    try {
      const updated = await adminRequest<Word>(
        `/api/admin/words/${encodeURIComponent(selected.id)}/status`,
        token.trim(),
        { status: nextStatus,
          blockReason: nextStatus === 'blocked' ? reason.trim() : null },
      );
      setPage(current => current ? {
        ...current,
        items: current.items.map(item => item.id === updated.id ? updated : item),
      } : current);
      setReason(updated.blockReason || '');
      setMessage(`${updated.word} durumu güncellendi.`);
      setRefresh(value => value + 1);
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : 'Kelime güncellenemedi.');
    } finally {
      setSaving(false);
    }
  }

  return <section className="admin-card" aria-label="Kelime yönetimi">
    <div className="admin-section-head">
      <h2>Kelime yönetimi</h2>
      <span>{page?.total ?? 0} kelime</span>
    </div>
    <p className="admin-hint">İçe aktarılan kelimeler beklemede başlar.
      Onay ve engelleme kararları sonraki importlarda korunur.</p>
    <form className="admin-word-filters" onSubmit={event => {
      event.preventDefault();
      setPageNumber(0);
      setSelectedId(null);
      setSearch(searchInput.trim());
    }}>
      <label className="admin-token">Kelime ara
        <input value={searchInput} maxLength={32}
          onChange={event => setSearchInput(event.target.value)}
          placeholder="Örn. ipek" />
      </label>
      <label className="admin-token">Durum
        <select value={status} onChange={event => {
          setStatus(event.target.value); setPageNumber(0); setSelectedId(null);
        }}>
          <option value="">Tümü</option><option value="pending">Beklemede</option>
          <option value="ok">Onaylı</option><option value="blocked">Engelli</option>
        </select>
      </label>
      <label className="admin-token">Seviye
        <select value={tier} onChange={event => {
          setTier(event.target.value); setPageNumber(0); setSelectedId(null);
        }}>
          <option value="">Tümü</option><option value="1">1 · çok yaygın</option>
          <option value="2">2 · yaygın</option><option value="3">3 · bilinen</option>
        </select>
      </label>
      <button type="submit" className="admin-action" disabled={!canManage || loading}>
        Ara
      </button>
    </form>
    {!canManage && <p role="status">Kelimeleri yönetmek için admin token gir.</p>}
    {error && <p role="alert" className="admin-errors">{error}</p>}
    {message && <p role="status" className="admin-ready">{message}</p>}
    {loading && <p role="status">Kelimeler yükleniyor…</p>}
    {canManage && page && <div className="admin-word-layout">
      <div>
        <div className="admin-report-scroll">
          <table className="admin-report-table admin-word-table">
            <thead><tr><th>Kelime</th><th>Durum</th><th>Seviye</th>
              <th>Sıra</th><th>Kaynak</th></tr></thead>
            <tbody>{page.items.length ? page.items.map(word =>
              <tr key={word.id} className={word.id === selectedId
                ? 'admin-report-active' : ''}>
                <td><button type="button" className="admin-report-button"
                  onClick={() => { setSelectedId(word.id);
                    setReason(word.blockReason || ''); setMessage(''); }}>
                  {word.word}</button></td>
                <td>{word.status}</td><td>{word.tier ?? '—'}</td>
                <td>{word.rank ?? '—'}</td><td>{word.source}</td>
              </tr>) : <tr><td colSpan={5}>Bu filtrede kelime yok.</td></tr>}</tbody>
          </table>
        </div>
        <div className="admin-report-pages">
          <button type="button" disabled={loading || pageNumber === 0}
            onClick={() => { setPageNumber(value => value - 1);
              setSelectedId(null); }}>Önceki</button>
          <span>Sayfa {page.page + 1} / {Math.max(1, page.totalPages)}</span>
          <button type="button" disabled={loading
            || pageNumber + 1 >= page.totalPages}
            onClick={() => { setPageNumber(value => value + 1);
              setSelectedId(null); }}>Sonraki</button>
        </div>
      </div>
      <aside className="admin-word-detail">
        {selected ? <>
          <h3>{selected.word}</h3>
          <p>{selected.length} harf · {selected.pos || 'Tür belirtilmedi'}
            {' · '}{selected.source}</p>
          <p>Durum: <strong>{selected.status}</strong></p>
          {usage && (usage.upcomingDates.length > 0 || usage.spareCount > 0) &&
            <p role="status" className="admin-errors">
              Bu kelime {usage.upcomingDates.length > 0
                ? `yaklaşan ${usage.upcomingDates.join(', ')} günlerinde` : ''}
              {usage.spareCount > 0
                ? ` ${usage.spareCount} yedek bölümde` : ''} kullanılıyor.
              Engellemek kaydedilmiş tahtaları değiştirmez; yayın öncesi incele.
            </p>}
          <label className="admin-token">Engelleme nedeni
            <textarea value={reason} maxLength={240} disabled={saving}
              onChange={event => setReason(event.target.value)}
              placeholder="Engelleme nedenini yaz" />
          </label>
          <div className="admin-word-actions">
            <button type="button" disabled={saving}
              onClick={() => void changeStatus('ok')}>Onayla</button>
            <button type="button" disabled={saving}
              onClick={() => void changeStatus('blocked')}>Engelle</button>
            <button type="button" disabled={saving}
              onClick={() => void changeStatus('pending')}>Beklet</button>
          </div>
        </> : <p>İncelemek için bir kelime seç.</p>}
      </aside>
    </div>}
  </section>;
}
