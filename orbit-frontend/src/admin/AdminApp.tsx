import { useMemo, useState } from 'react';
const localAdminProxy = import.meta.env.DEV && import.meta.env.VITE_ORBIT_ADMIN_PROXY === 'true';
import { apiBase } from '../api.ts';
import './admin.css';
import AdminDashboard from './AdminDashboard.tsx';
import AdminGeneratorImport from './AdminGeneratorImport.tsx';
import AdminStandbyList from './AdminStandbyList.tsx';

type Point = { x: number; y: number };
type Word = { id: number; dir: 'H' | 'V'; cells: number[] };
type StandbyDraft = {
  langCode: 'tr'; schemaVersion: 1; templateId: string;
  cols: number; rows: number; cells: { id: number; x: number; y: number }[];
  words: Word[]; solution: string[]; start: string[];
  par: number; budget: number; difficulty: null;
  wordListVersion: string; seed: null;
};
type StandbyResponse = { id: string; approvedAt: string | null };

const alphabet = 'ABCÇDEFGĞHIİJKLMNOÖPRSŞTUÜVYZ';
const key = (x: number, y: number) => `${x}:${y}`;
const starter: Point[] = [
  { x: 1, y: 0 }, { x: 0, y: 1 }, { x: 1, y: 1 },
  { x: 2, y: 1 }, { x: 3, y: 1 }, { x: 1, y: 2 }, { x: 1, y: 3 },
];
const starterSolution = ['M', 'K', 'A', 'L', 'E', 'S', 'A'];
const starterStart = ['A', 'E', 'A', 'S', 'K', 'L', 'M'];

function initialLetters(letters: string[]) {
  return Object.fromEntries(starter.map(({ x, y }, i) => [key(x, y), letters[i]]));
}

function deriveWords(cells: StandbyDraft['cells'], cols: number, rows: number): Word[] {
  const byPosition = new Map(cells.map(cell => [key(cell.x, cell.y), cell.id]));
  const words: Omit<Word, 'id'>[] = [];
  for (const dir of ['H', 'V'] as const) {
    for (let y = 0; y < rows; y++) {
      for (let x = 0; x < cols; x++) {
        if (!byPosition.has(key(x, y))) continue;
        const previous = dir === 'H' ? key(x - 1, y) : key(x, y - 1);
        if (byPosition.has(previous)) continue;
        const ids: number[] = [];
        for (let nx = x, ny = y; byPosition.has(key(nx, ny));
             dir === 'H' ? nx++ : ny++) {
          ids.push(byPosition.get(key(nx, ny))!);
        }
        if (ids.length > 1) words.push({ dir, cells: ids });
      }
    }
  }
  words.sort((a, b) => a.cells[0] - b.cells[0] || (a.dir === 'H' ? -1 : 1));
  return words.map((word, id) => ({ ...word, id }));
}

function prepareDraft(
    cols: number, rows: number, chosen: Set<string>,
    solutionByCell: Record<string, string>, startByCell: Record<string, string>,
    par: number, templateId: string,
): { draft: StandbyDraft; errors: string[] } {
  const cells: StandbyDraft['cells'] = [];
  for (let y = 0; y < rows; y++) for (let x = 0; x < cols; x++) {
    if (chosen.has(key(x, y))) cells.push({ id: cells.length, x, y });
  }
  const words = deriveWords(cells, cols, rows);
  const solution = cells.map(cell => (solutionByCell[key(cell.x, cell.y)] || '').toLocaleUpperCase('tr-TR'));
  const start = cells.map(cell => (startByCell[key(cell.x, cell.y)] || '').toLocaleUpperCase('tr-TR'));
  const draft: StandbyDraft = {
    langCode: 'tr', schemaVersion: 1, templateId: templateId.trim(),
    cols, rows, cells, words, solution, start, par, budget: par + 5,
    difficulty: null, wordListVersion: 'manual-admin', seed: null,
  };
  const errors: string[] = [];
  if (!draft.templateId) errors.push('Şablon adı zorunludur.');
  if (!cells.length) errors.push('Tahtaya en az bir hücre ekle.');
  if ([...solution, ...start].some(letter => letter.length !== 1 || !alphabet.includes(letter))) {
    errors.push('Her hücrenin çözüm ve başlangıç alanına bir Türkçe büyük harf gir.');
  }
  if ([...solution].sort().join('') !== [...start].sort().join('')) {
    errors.push('Başlangıç harfleri çözümdeki harflerle aynı sayıda olmalı.');
  }
  if (!Number.isInteger(par) || par < 1 || par >= cells.length) {
    errors.push('Par değeri 1 ile hücre sayısından bir eksik arasında olmalı.');
  }
  if (!words.length || words.some(word => word.cells.length < 3 || word.cells.length > 6)) {
    errors.push('Her yatay veya dikey kelime 3–6 hücre uzunluğunda olmalı.');
  }
  const covered = new Set(words.flatMap(word => word.cells));
  if (covered.size !== cells.length) errors.push('Her hücre en az bir kelimenin parçası olmalı.');
  const edges = new Set(words.flatMap(word => word.cells.slice(1).map((id, i) => `${word.cells[i]}:${id}`)));
  for (let i = 0; i < cells.length; i++) for (let j = i + 1; j < cells.length; j++) {
    if (Math.abs(cells[i].x - cells[j].x) + Math.abs(cells[i].y - cells[j].y) === 1
        && !edges.has(`${i}:${j}`)) {
      errors.push('Birbirine değen hücreler aynı kelimenin içinde olmalı.');
      i = cells.length;
      break;
    }
  }
  if (words.some(word => word.cells.every(id => start[id] === solution[id]))) {
    errors.push('Her kelimede başlangıçta en az bir yanlış konumdaki harf bulunmalı.');
  }
  return { draft, errors: [...new Set(errors)] };
}

async function adminRequest<T>(path: string, token: string, body?: unknown): Promise<T> {
  if (!apiBase) throw Error('Önce .env.local içinde VITE_ORBIT_API_BASE_URL ayarla.');
  let response: Response;
  try {
    response = await fetch(`${localAdminProxy ? '' : apiBase}${path}`, {
      method: 'POST',
      headers: {
        ...(localAdminProxy ? {} : { 'X-Orbit-Admin-Token': token }),
        ...(body === undefined ? {} : { 'Content-Type': 'application/json' }),
      },
      body: body === undefined ? undefined : JSON.stringify(body),
    });
  } catch {
    throw Error('Backend bağlantısı kurulamadı. API adresini ve admin CORS ayarını kontrol et.');
  }
  if (!response.ok) {
    const error = await response.json().catch(() => null) as { code?: string; message?: string } | null;
    throw Error(error?.message || error?.code || `Sunucu hatası (${response.status}).`);
  }
  return response.json() as Promise<T>;
}

export default function AdminApp() {
  const [cols, setCols] = useState(4);
  const [rows, setRows] = useState(4);
  const [chosen, setChosen] = useState(() => new Set(starter.map(({ x, y }) => key(x, y))));
  const [solution, setSolution] = useState(() => initialLetters(starterSolution));
  const [start, setStart] = useState(() => initialLetters(starterStart));
  const [selected, setSelected] = useState<string | null>(key(1, 1));
  const [templateId, setTemplateId] = useState('plus');
  const [par, setPar] = useState(3);
  const [token, setToken] = useState('');
  const canManage = localAdminProxy || !!token.trim();
  const [standbyId, setStandbyId] = useState<string | null>(null);
  const [approved, setApproved] = useState(false);
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState('');

  const { draft, errors } = useMemo(
      () => prepareDraft(cols, rows, chosen, solution, start, par, templateId),
      [cols, rows, chosen, solution, start, par, templateId],
  );
  const point = selected && chosen.has(selected) ? selected : null;

  function invalidate() {
    setStandbyId(null);
    setApproved(false);
    setMessage('Değişiklikler henüz kaydedilmedi.');
  }

  function toggleCell(position: string) {
    invalidate();
    const next = new Set(chosen);
    if (next.has(position)) {
      next.delete(position);
      if (selected === position) setSelected(null);
    } else {
      next.add(position);
      setSelected(position);
    }
    setChosen(next);
  }

  function changeLetter(kind: 'start' | 'solution', value: string) {
    if (!point) return;
    const letter = value.toLocaleUpperCase('tr-TR').slice(-1);
    invalidate();
    if (kind === 'start') setStart(current => ({ ...current, [point]: letter }));
    else setSolution(current => ({ ...current, [point]: letter }));
  }

  async function run(action: () => Promise<void>) {
    setBusy(true);
    setMessage('İşlem sürüyor…');
    try { await action(); }
    catch (error) { setMessage(error instanceof Error ? error.message : 'İşlem başarısız.'); }
    finally { setBusy(false); }
  }

  return <div className="admin-shell">
    <header className="admin-header">
      <div><span className="admin-eyebrow">ORBIT / YÖNETİM</span><h1>Günlük bölüm editörü</h1>
        <p>Hücreleri seç, harfleri yerleştir ve bölümü yayına hazırla.</p></div>
      <a href="/orbit-frontend/public">Oyuna dön ↗</a>
    </header>
    <main className="admin-layout">
      <section className="admin-card admin-editor" aria-label="Tahta editörü">
        <div className="admin-section-head"><h2>Tahta</h2><span>{draft.cells.length} hücre · {draft.words.length} kelime</span></div>
        <div className="admin-fields admin-fields--compact">
          <label>Sütun <input type="number" min="1" max="6" value={cols} onChange={e => {
            setCols(Math.min(6, Math.max(1, Number(e.target.value) || 1))); invalidate();
          }} /></label>
          <label>Satır <input type="number" min="1" max="8" value={rows} onChange={e => {
            setRows(Math.min(8, Math.max(1, Number(e.target.value) || 1))); invalidate();
          }} /></label>
          <label>Şablon adı <input value={templateId} maxLength={32} onChange={e => {
            setTemplateId(e.target.value); invalidate();
          }} /></label>
          <label>Par <input type="number" min="1" max="30" value={par} onChange={e => {
            setPar(Number(e.target.value)); invalidate();
          }} /></label>
        </div>
        <p className="admin-hint">Boş kareye dokunarak hücre ekle. Dolu kareyi seçip harflerini düzenle; tekrar dokunarak kaldır.</p>
        <div className="admin-board" style={{ gridTemplateColumns: `repeat(${cols}, minmax(0, 64px))` }}>
          {Array.from({ length: rows * cols }, (_, index) => {
            const position = key(index % cols, Math.floor(index / cols));
            const active = chosen.has(position);
            return <button type="button" key={position}
                           aria-label={`${Math.floor(index / cols) + 1}. satır ${index % cols + 1}. sütun${active ? `, ${solution[position] || 'boş'}` : ', hücre ekle'}`}
                           aria-pressed={selected === position && active}
                           className={`admin-cell ${active ? 'admin-cell--active' : ''} ${selected === position ? 'admin-cell--selected' : ''}`}
                           onClick={() => active && selected !== position ? setSelected(position) : toggleCell(position)}>
              {active ? solution[position] || '·' : '+'}
            </button>;
          })}
        </div>
        <div className="admin-selected">
          <h3>{point ? `Seçilen hücre (${point.replace(':', ', ')})` : 'Düzenlemek için hücre seç'}</h3>
          <div className="admin-fields admin-fields--compact">
            <label>Çözüm harfi <input aria-label="Çözüm harfi" disabled={!point} value={point ? solution[point] || '' : ''} maxLength={2}
                                      onChange={e => changeLetter('solution', e.target.value)} /></label>
            <label>Başlangıç harfi <input aria-label="Başlangıç harfi" disabled={!point} value={point ? start[point] || '' : ''} maxLength={2}
                                          onChange={e => changeLetter('start', e.target.value)} /></label>
          </div>
        </div>
      </section>
      <aside className="admin-sidebar">
        <section className="admin-card">
          <div className="admin-section-head"><h2>Kelime önizlemesi</h2><span>Otomatik</span></div>
          {draft.words.length ? <div className="admin-words">{draft.words.map(word =>
                  <div key={word.id}><span>{word.dir === 'H' ? 'Yatay' : 'Dikey'} · {word.cells.length} harf</span>
                    <strong>{word.cells.map(id => draft.solution[id] || '_').join('')}</strong></div>)}</div>
              : <p className="admin-hint">Yan yana en az üç hücre seçince kelime oluşur.</p>}
          <p className="admin-hint">Kelime geçerliliği ve gerçek en kısa çözüm otomatik hesaplanmaz; yayından önce gözden geçir.</p>
        </section>
        <section className="admin-card">
          <div className="admin-section-head"><h2>Kontrol ve yayın</h2><span>{errors.length ? `${errors.length} uyarı` : 'Hazır'}</span></div>
          {errors.length ? <ul className="admin-errors">{errors.map(error => <li key={error}>{error}</li>)}</ul>
              : <p className="admin-ready">Yapısal kontroller tamam. İçeriği inceleyip yedek olarak kaydedebilirsin.</p>}
          {!localAdminProxy && <label className="admin-token">Admin token <input type="password" autoComplete="off" value={token}
                                                                                 placeholder="X-Orbit-Admin-Token" onChange={e => setToken(e.target.value)} /></label>}
          <button className="admin-action" disabled={busy || errors.length > 0 || !canManage} onClick={() => void run(async () => {
            const result = await adminRequest<StandbyResponse>('/api/admin/levels/standby', token.trim(), draft);
            setStandbyId(result.id); setApproved(!!result.approvedAt);
            setMessage(`Yedek bölüm kaydedildi: ${result.id}`);
          })}>1 · Yedek bölümü kaydet</button>
          <button className="admin-action admin-action--secondary" disabled={busy || !standbyId || approved || !canManage}
                  onClick={() => void run(async () => {
                    await adminRequest<StandbyResponse>(`/api/admin/levels/standby/${encodeURIComponent(standbyId!)}/approve`, token.trim());
                    setApproved(true); setMessage('Yedek bölüm onaylandı.');
                  })}>2 · Yedek bölümü onayla</button>
          <p className="admin-hint">Yayın tarihini aşağıdaki Yedek bölümler listesinden, yayımlamak istediğin bölümü seçerek belirle.</p>
          {message && <p className="admin-message" role="status">{message}</p>}
        </section>
      </aside>
    </main>
    <div style={{ maxWidth: 1190, margin: '0 auto', padding: '0 24px 64px' }}>
      <AdminGeneratorImport token={token} />
      <AdminStandbyList token={token} />
      <AdminDashboard token={token} onTokenChange={setToken} />
    </div>
  </div>;
}
