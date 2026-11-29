import { useState } from 'react';
import { apiBase } from '../api.ts';

const localAdminProxy =
    import.meta.env.DEV && import.meta.env.VITE_ORBIT_ADMIN_PROXY === 'true';

type Cell = { id: number; x: number; y: number };
type Word = { id: number; dir: 'H' | 'V'; cells: number[] };

type StandbyLevel = {
    id: string;
    templateId: string;
    cols: number;
    rows: number;
    cells: Cell[];
    words: Word[];
    solution: string[];
    start: string[];
    par: number;
    budget: number;
    wordListVersion: string | null;
    approvedAt: string | null;
};

type StandbyPage = {
    items: StandbyLevel[];
    page: number;
    size: number;
    total: number;
    totalPages: number;
};

function Board({
                   level,
                   letters,
                   label,
               }: {
    level: StandbyLevel;
    letters: string[];
    label: string;
}) {
    const positions = new Map(
        level.cells.map(cell => [`${cell.x}:${cell.y}`, cell.id])
    );

    return (
        <div>
            <strong>{label}</strong>
            <div
                aria-label={label}
                style={{
                    display: 'grid',
                    gridTemplateColumns: `repeat(${level.cols}, 42px)`,
                    gap: 4,
                    marginTop: 10,
                }}
            >
                {Array.from({ length: level.cols * level.rows }, (_, index) => {
                    const x = index % level.cols;
                    const y = Math.floor(index / level.cols);
                    const id = positions.get(`${x}:${y}`);

                    return (
                        <span
                            key={index}
                            style={{
                                width: 42,
                                height: 42,
                                display: 'grid',
                                placeItems: 'center',
                                borderRadius: 8,
                                border: id === undefined ? 'none' : '1px solid #327481',
                                background: id === undefined ? 'transparent' : '#e5f2f1',
                                fontWeight: 700,
                            }}
                        >
              {id === undefined ? '' : letters[id]}
            </span>
                    );
                })}
            </div>
        </div>
    );
}

export default function AdminStandbyList({ token }: { token: string }) {
    const [page, setPage] = useState<StandbyPage | null>(null);
    const [pageNumber, setPageNumber] = useState(0);
    const [selectedId, setSelectedId] = useState<string | null>(null);
    const [publishDate, setPublishDate] = useState('');
    const [deletePending, setDeletePending] = useState<string | null>(null);
    const [busy, setBusy] = useState(false);
    const [error, setError] = useState('');
    const [message, setMessage] = useState('');

    const selected = page?.items.find(item => item.id === selectedId);

    async function load(targetPage: number) {
        if (!localAdminProxy && !token.trim()) {
            setError('Önce admin token gir.');
            return;
        }
        if (!localAdminProxy && !apiBase) {
            setError('VITE_ORBIT_API_BASE_URL tanımlı değil.');
            return;
        }

        setBusy(true);
        setError('');

        try {
            const response = await fetch(
                `${localAdminProxy ? '' : apiBase}/api/admin/levels/standby?lang=tr&page=${targetPage}&size=20`,
                {
                    headers: localAdminProxy
                        ? {}
                        : { 'X-Orbit-Admin-Token': token.trim() },
                }
            );

            if (!response.ok) {
                const problem = await response.json().catch(() => null) as
                    { message?: string; code?: string } | null;
                throw new Error(
                    problem?.message || problem?.code || `HTTP ${response.status}`
                );
            }

            const result = await response.json() as StandbyPage;
            setPage(result);
            setPageNumber(targetPage);
            setSelectedId(current =>
                result.items.some(item => item.id === current)
                    ? current : result.items[0]?.id ?? null
            );
            return result;
        } catch (cause) {
            setError(cause instanceof Error ? cause.message : 'Liste alınamadı.');
            return null;
        } finally {
            setBusy(false);
        }
    }

    async function changeSelected(
        method: 'POST' | 'DELETE',
        path: string,
        body?: unknown
    ) {
        if (!selected) return;

        setBusy(true);
        setError('');
        setMessage('');
        try {
            const response = await fetch(
                `${localAdminProxy ? '' : apiBase}/api/admin/levels${path}`,
                {
                    method,
                    headers: {
                        ...(localAdminProxy ? {} : {
                            'X-Orbit-Admin-Token': token.trim(),
                        }),
                        ...(body === undefined ? {} : {
                            'Content-Type': 'application/json',
                        }),
                    },
                    body: body === undefined ? undefined : JSON.stringify(body),
                }
            );

            if (!response.ok) {
                const problem = await response.json().catch(() => null) as
                    { message?: string; code?: string; detail?: string } | null;
                throw new Error(
                    problem?.message || problem?.detail || problem?.code ||
                    `İşlem başarısız (HTTP ${response.status}).`
                );
            }

            const result = response.status === 204
                ? null
                : await response.json();
            const updatedPage = await load(pageNumber);
            if (
                method === 'DELETE' && updatedPage &&
                updatedPage.items.length === 0 && pageNumber > 0
            ) {
                await load(pageNumber - 1);
            }
            return { data: result };
        } catch (cause) {
            setError(cause instanceof Error ? cause.message : 'İşlem başarısız.');
            return null;
        } finally {
            setBusy(false);
        }
    }

    return (
        <section className="admin-card" aria-label="Yedek bölümler">
            <div className="admin-section-head">
                <h2>Yedek bölümler</h2>
                <button type="button" disabled={busy} onClick={() => void load(pageNumber)}>
                    {busy ? 'Yükleniyor…' : 'Listeyi getir / yenile'}
                </button>
            </div>

            {error && <p role="alert" className="admin-errors">{error}</p>}
            {page && <p className="admin-hint">Toplam {page.total} yedek bölüm</p>}

            {page?.items.map(item => (
                <div key={item.id} style={{ margin: '10px 0' }}>
                    <button
                        type="button"
                        className="admin-report-button"
                        onClick={() => {
                            setSelectedId(item.id);
                            setPublishDate('');
                            setDeletePending(null);
                            setMessage('');
                        }}
                        aria-pressed={selectedId === item.id}
                    >
                        {item.templateId} · par {item.par} ·{' '}
                        {item.approvedAt ? 'Onaylı' : 'Taslak'} · {item.id}
                    </button>
                </div>
            ))}

            {page && page.items.length === 0 && (
                <p className="admin-hint">Bu sayfada yedek bölüm yok.</p>
            )}

            {page && page.totalPages > 1 && (
                <div className="admin-report-pages">
                    <button
                        type="button"
                        disabled={busy || pageNumber === 0}
                        onClick={() => void load(pageNumber - 1)}
                    >
                        Önceki
                    </button>
                    <span>{pageNumber + 1} / {page.totalPages}</span>
                    <button
                        type="button"
                        disabled={busy || pageNumber + 1 >= page.totalPages}
                        onClick={() => void load(pageNumber + 1)}
                    >
                        Sonraki
                    </button>
                </div>
            )}

            {selected && (
                <div style={{ marginTop: 22 }}>
                    <h3>{selected.templateId} · {selected.id}</h3>
                    <p className="admin-hint">
                        Par: {selected.par} · Hamle hakkı: {selected.budget} ·
                        Kelime listesi: {selected.wordListVersion || 'Belirtilmemiş'}
                    </p>

                    <div style={{ display: 'flex', flexWrap: 'wrap', gap: 32 }}>
                        <Board level={selected} letters={selected.start} label="Başlangıç" />
                        <Board level={selected} letters={selected.solution} label="Çözüm" />
                    </div>

                    <p className="admin-hint">
                        Kelimeler: {selected.words.map(word =>
                        `${word.dir === 'H' ? 'Yatay' : 'Dikey'} ` +
                        word.cells.map(id => selected.solution[id]).join('')
                    ).join(' · ')}
                    </p>

                    {!selected.approvedAt && (
                        <button
                            type="button"
                            className="admin-action admin-action--secondary"
                            disabled={busy}
                            onClick={() => void (async () => {
                                const saved = await changeSelected(
                                    'POST',
                                    `/standby/${encodeURIComponent(selected.id)}/approve`
                                );
                                if (saved) setMessage('Yedek bölüm onaylandı.');
                            })()}
                        >
                            Yedeği onayla
                        </button>
                    )}

                    <label className="admin-token">
                        Yayın tarihi
                        <input
                            type="date"
                            value={publishDate}
                            disabled={busy}
                            onChange={event => setPublishDate(event.target.value)}
                        />
                    </label>
                    <button
                        type="button"
                        className="admin-action"
                        disabled={busy || !selected.approvedAt || !publishDate}
                        onClick={() => void (async () => {
                            const response = await changeSelected(
                                'POST', '/publish',
                                {
                                    date: publishDate,
                                    langCode: 'tr',
                                    emergency: false,
                                    standbyId: selected.id,
                                }
                            );
                            const published = response?.data as {
                                date: string; puzzleId: number; revision: number
                            } | undefined;
                            if (published) {
                                setPublishDate('');
                                setMessage(
                                    `${published.date} tarihine kaydedildi · ` +
                                    `bölüm ${published.puzzleId} · sürüm ${published.revision}`
                                );
                            }
                        })()}
                    >
                        Seçili yedeği tarihe yayımla
                    </button>

                    <div style={{ marginTop: 20 }}>
                        {deletePending === selected.id ? (
                            <div role="group" aria-label="Silme onayı">
                                <p className="admin-errors">
                                    Bu yedek kalıcı olarak silinsin mi?
                                </p>
                                <button
                                    type="button"
                                    disabled={busy}
                                    onClick={() => void (async () => {
                                        const id = selected.id;
                                        const deleted = await changeSelected(
                                            'DELETE', `/standby/${encodeURIComponent(id)}`
                                        );
                                        setDeletePending(null);
                                        if (deleted) setMessage(`${id} silindi.`);
                                    })()}
                                >
                                    Evet, sil
                                </button>{' '}
                                <button type="button" disabled={busy}
                                        onClick={() => setDeletePending(null)}>
                                    Vazgeç
                                </button>
                            </div>
                        ) : (
                            <button type="button" disabled={busy}
                                    onClick={() => setDeletePending(selected.id)}>
                                Gereksiz yedeği sil
                            </button>
                        )}
                    </div>
                </div>
            )}

            {message && <p className="admin-ready" role="status">{message}</p>}
        </section>
    );
}