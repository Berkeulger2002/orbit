import { useCallback, useEffect, useState, type ChangeEvent } from 'react';
import { apiBase } from '../api.ts';
import type { Level } from '../game/game.ts';
import AdminCandidatePlay from './AdminCandidatePlay.tsx';

const localAdminProxy = import.meta.env.DEV
  && import.meta.env.VITE_ORBIT_ADMIN_PROXY === 'true';
const localGenerator = import.meta.env.DEV;
const stagingGenerator = import.meta.env.VITE_ORBIT_STAGING_GENERATOR === 'true';

type GeneratedBattle = Partial<Level> & {
  puzzleHash?: string;
  shapeHash?: string;
  levelHash?: string;
  level?: Partial<Level>;
  clues?: string[];
};

type PublishedBattle = {
  puzzleHash: string;
  level: Level;
  clues: string[];
  publishedAt: string;
};

function todayInIstanbul(): string {
  return new Intl.DateTimeFormat('en-CA', {
    timeZone: 'Europe/Istanbul', year: 'numeric', month: '2-digit', day: '2-digit',
  }).format(new Date());
}

function prepare(value: GeneratedBattle): Level {
  const raw = value.level ?? value;
  if (raw.cols !== 6 || raw.rows !== 6 || !Array.isArray(raw.cells)
    || !Array.isArray(raw.words) || !Array.isArray(raw.start)
    || !Array.isArray(raw.solution) || !Number.isInteger(raw.par)) {
    throw new Error('6×6 Battle adayı gerekli. generator/battle.py çıktısını seç.');
  }
  const identity = value.levelHash || value.puzzleHash || '1';
  return {
    schemaVersion: 1,
    puzzleId: Math.max(1, parseInt(identity.slice(0, 7), 16) || 1),
    revision: 1,
    date: todayInIstanbul(),
    langCode: 'tr',
    templateId: 'battle-freeform',
    cols: raw.cols,
    rows: raw.rows,
    cells: raw.cells,
    words: raw.words,
    start: raw.start,
    solution: raw.solution,
    par: raw.par!,
    budget: raw.par! + 5,
  } as Level;
}

function wordText(level: Level, ids: number[]): string {
  return ids.map(id => level.solution[id]).join('');
}

function Preview({ level, letters, title }: {
  level: Level; letters: string[]; title: string;
}) {
  const cells = new Map(level.cells.map(cell => [`${cell.x}:${cell.y}`, cell.id]));
  return <div className="admin-battle-preview">
    <h3>{title}</h3>
    <div className="admin-battle-grid" aria-label={`${title} tahtası`}>
      {Array.from({ length: 36 }, (_, index) => {
        const id = cells.get(`${index % 6}:${Math.floor(index / 6)}`);
        return <span key={index} className={id === undefined ? 'empty' : ''}>
          {id === undefined ? '' : letters[id]}
        </span>;
      })}
    </div>
  </div>;
}

export default function AdminBattleLevels({ token }: { token: string }) {
  const [candidate, setCandidate] = useState<Level | null>(null);
  const [clues, setClues] = useState<string[]>([]);
  const [published, setPublished] = useState<PublishedBattle[]>([]);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const [message, setMessage] = useState('');
  const [playing, setPlaying] = useState(false);

  const request = useCallback(async <T,>(path: string, method = 'GET', body?: unknown): Promise<T> => {
    if (!localAdminProxy && !token.trim()) throw new Error('Önce admin token gir.');
    const response = await fetch(`${localAdminProxy ? '' : apiBase}/api/admin/battle/levels${path}`, {
      method,
      headers: {
        ...(!localAdminProxy ? { 'X-Orbit-Admin-Token': token.trim() } : {}),
        ...(body === undefined ? {} : { 'Content-Type': 'application/json' }),
      },
      body: body === undefined ? undefined : JSON.stringify(body),
    });
    if (!response.ok) {
      const problem = await response.json().catch(() => null) as { detail?: string; message?: string } | null;
      throw new Error(problem?.detail || problem?.message
        || `Battle bölümü isteği başarısız (HTTP ${response.status}).`);
    }
    return response.json() as Promise<T>;
  }, [token]);

  const loadPublished = useCallback(async () => {
    try { setPublished(await request<PublishedBattle[]>('')); }
    catch (cause) { setError(cause instanceof Error ? cause.message : 'Bölümler alınamadı.'); }
  }, [request]);

  useEffect(() => {
    if (localAdminProxy || token.trim()) void loadPublished();
  }, [loadPublished, token]);

  function select(value: GeneratedBattle) {
    const level = prepare(value);
    setCandidate(level);
    setClues(Array.isArray(value.clues) && value.clues.length === level.words.length
      ? value.clues : level.words.map(() => ''));
    setPlaying(false);
    setMessage('Aday hazır. Kelime ipuçlarını girip doğrula.');
  }

  async function generate() {
    setBusy(true); setError(''); setMessage('');
    try {
      const response = await fetch(localGenerator
        ? '/__orbit-local/generate-battle'
        : `${apiBase}/api/admin/battle/levels/generate`, {
        method: 'POST',
        headers: localGenerator ? {} : { 'X-Orbit-Admin-Token': token.trim() },
      });
      const data = await response.json() as GeneratedBattle & { message?: string };
      if (!response.ok) throw new Error(data.message || `Aday üretilemedi (HTTP ${response.status}).`);
      select(data);
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : 'Aday üretilemedi.');
    } finally { setBusy(false); }
  }

  async function loadFile(event: ChangeEvent<HTMLInputElement>) {
    const file = event.target.files?.[0];
    event.target.value = '';
    if (!file) return;
    setError(''); setMessage('');
    try {
      if (file.size > 32_000) throw new Error('Battle JSON dosyası 32 KB sınırını aşıyor.');
      select(JSON.parse(await file.text()) as GeneratedBattle);
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : 'Dosya okunamadı.');
    }
  }

  async function submit(publish: boolean) {
    if (!candidate) return;
    setBusy(true); setError(''); setMessage('');
    try {
      const payload = { level: candidate, clues };
      if (publish) {
        const saved = await request<PublishedBattle>('', 'POST', payload);
        setMessage(`Battle bölümü yayımlandı · ${saved.puzzleHash.slice(0, 12)}`);
        setCandidate(null);
        await loadPublished();
      } else {
        await request('/validate', 'POST', payload);
        setMessage('6×6 aday doğrulandı. Yayınlanmaya hazır.');
      }
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : 'İşlem başarısız.');
    } finally { setBusy(false); }
  }

  return <section className="admin-panel admin-battle-levels" aria-label="Battle bölümleri">
    <h2>Multiplayer · 6×6 bölüm oluşturucu</h2>
    <p className="admin-hint">Battle bölümleri günlük oyundan ayrıdır. Yayınlanan bölüm sonraki eşleşmelerin havuzuna hemen girer.</p>
    {(localGenerator || stagingGenerator) && <button type="button" className="admin-action"
      disabled={busy || (!localGenerator && !token.trim())} onClick={() => void generate()}>
      {busy ? 'Üretiliyor…' : 'Onaylı kelimelerden 6×6 aday üret'}
    </button>}
    <p className="admin-hint">Hazır aday yükle: <code>python3 generator/battle.py generate --seed 42 --count 1 --exact-6x6</code></p>
    <label>Battle aday JSON
      <input type="file" accept=".json,application/json" disabled={busy}
        onChange={event => void loadFile(event)} />
    </label>
    {error && <p className="admin-errors" role="alert">{error}</p>}
    {message && <p className="admin-ready" role="status">{message}</p>}
    {candidate && <div className="admin-battle-candidate">
      <p>{candidate.cols}×{candidate.rows} · {candidate.cells.length} hücre · {candidate.words.length} kelime · par {candidate.par}</p>
      <div className="admin-battle-previews">
        <Preview level={candidate} letters={candidate.start} title="Başlangıç" />
        <Preview level={candidate} letters={candidate.solution} title="Çözüm" />
      </div>
      <div className="admin-battle-clues">
        <h3>Baykuş ipuçları</h3>
        {candidate.words.map((word, index) => <label key={word.id}>
          {index + 1}. {word.dir === 'H' ? 'Yatay' : 'Dikey'} · {wordText(candidate, word.cells)}
          <input type="text" maxLength={180} value={clues[index] ?? ''}
            onChange={event => setClues(previous => previous.map((item, at) =>
              at === index ? event.target.value : item))}
            placeholder="Kelimeyi söylemeden kısa bir ipucu yaz" />
        </label>)}
      </div>
      <div className="admin-battle-actions">
        <button type="button" disabled={busy} onClick={() => setPlaying(value => !value)}>
          {playing ? 'Önizlemeyi kapat' : 'Adayı dene'}</button>
        <button type="button" disabled={busy} onClick={() => void submit(false)}>Doğrula</button>
        <button type="button" className="admin-action" disabled={busy || clues.some(clue => clue.trim().length < 8)}
          onClick={() => void submit(true)}>Battle havuzuna yayınla</button>
      </div>
      {playing && <AdminCandidatePlay key={candidate.puzzleId} level={candidate} />}
    </div>}
    <div className="admin-battle-published">
      <h3>Yayınlanan Battle bölümleri · {published.length}</h3>
      <button type="button" disabled={busy} onClick={() => void loadPublished()}>Listeyi yenile</button>
      {published.map(item => <p key={item.puzzleHash}>
        {item.puzzleHash.slice(0, 12)} · {item.level.cells.length} hücre · {item.level.words.length} kelime · par {item.level.par}
      </p>)}
    </div>
  </section>;
}
