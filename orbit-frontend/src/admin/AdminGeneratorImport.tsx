import { useState, type ChangeEvent } from 'react';
import { apiBase } from '../api.ts';

const localAdminProxy =
    import.meta.env.DEV && import.meta.env.VITE_ORBIT_ADMIN_PROXY === 'true';

type Cell = { id: number; x: number; y: number };
type Word = { id: number; dir: 'H' | 'V'; cells: number[] };
type GenerationMethod = 'shuffle' | 'cycles' | 'target';
type TemplateFamily = 'auto' | 'cross' | 'fork' | 'chain' | 'tower'
    | 'comb' | 'bend' | 'ladder' | 'bridge' | 'spine' | 'star';

const templateOptions: { value: TemplateFamily; label: string; detail: string }[] = [
    { value: 'auto', label: 'Otomatik: farklı biçimler', detail: 'Seed değiştikçe biçim ve kelime sayısı değişir.' },
    { value: 'cross', label: 'Kesişim · 2 kelime', detail: 'İki kelime tek noktada kesişir.' },
    { value: 'fork', label: 'Çatal · 3 kelime', detail: 'Bir yatay kelimeden iki dikey kol ayrılır.' },
    { value: 'chain', label: 'Zincir · 3 kelime', detail: 'Kelimeler birbirine sırayla bağlanır.' },
    { value: 'tower', label: 'Kule · 4 kelime', detail: 'Uzun dikey gövde üç yatayı birleştirir.' },
    { value: 'comb', label: 'Tarak · 4 kelime', detail: 'Yatay gövdeden üç kol iner.' },
    { value: 'bend', label: 'Kıvrım · 4 kelime', detail: 'Kelimeler yön değiştirerek ilerler.' },
    { value: 'ladder', label: 'Merdiven · 4 kelime', detail: 'İki yatay ve iki dikey bağlantı vardır.' },
    { value: 'bridge', label: 'Köprü · 4 kelime', detail: 'İki dikey ayak yatay kelimelerle birleşir.' },
    { value: 'spine', label: 'Dallı gövde · 4 kelime', detail: 'Dikey gövdeden yatay dallar çıkar.' },
    { value: 'star', label: 'Yıldız · 5 kelime', detail: 'Dikey gövdeye dört yatay dal bağlanır.' },
];

const methodDescriptions: Record<GenerationMethod, string> = {
    shuffle: 'Bütün harfleri karıştırır; tahta biçimini değiştirmez.',
    cycles: 'Harfleri küçük döngüler hâlinde kaydırır; tahta biçimini değiştirmez.',
    target: 'Başlangıç harflerini hedef hamle sayısına yakın seçer; tahta biçimini değiştirmez.',
};

type GeneratedLevel = {
    schemaVersion: number;
    puzzleId: number;
    date: string;
    langCode: string;
    revision: number;
    templateId: string;
    cols: number;
    rows: number;
    cells: Cell[];
    words: Word[];
    solution: string[];
    start: string[];
    par: number;
    budget: number;
};
function difficultyFor(level: GeneratedLevel) {
    const missing = level.words.map(word => {
        const counts = new Map<string, number>();

        for (const id of word.cells) {
            if (level.start[id] === level.solution[id]) continue;
            const letter = level.solution[id];
            counts.set(letter, (counts.get(letter) ?? 0) + 1);
        }

        return counts;
    });

    let elsewhere = 0;

    for (let id = 0; id < level.start.length; id++) {
        if (level.start[id] === level.solution[id]) continue;

        const letter = level.start[id];
        const cellWords = level.words
            .filter(word => word.cells.includes(id))
            .sort((a, b) => Number(a.dir === 'V') - Number(b.dir === 'V'));

        let found = false;

        for (const word of cellWords) {
            const available = missing[word.id];
            const count = available.get(letter) ?? 0;

            if (count > 0) {
                available.set(letter, count - 1);
                found = true;
                break;
            }
        }

        if (!found) elsewhere++;
    }

    const occurrences = new Map<string, number>();
    for (const letter of level.solution) {
        occurrences.set(letter, (occurrences.get(letter) ?? 0) + 1);
    }

    let repeated = 0;
    for (const count of occurrences.values()) {
        repeated += Math.max(0, count - 1);
    }

    return {
        par: level.par,
        cells: level.cells.length,
        avgTier: 0,
        elsewhereAtStart: elsewhere,
        repeatedLetters: repeated,
    };
}
function PreviewBoard({
                          level,
                          letters,
                          title,
                      }: {
    level: GeneratedLevel;
    letters: string[];
    title: string;
}) {
    const positions = new Map<string, number>(
        level.cells.map(cell => [`${cell.x}:${cell.y}`, cell.id])
    );

    return (
        <div>
            <h4>{title}</h4>
            <div
                aria-label={`${title} tahtası`}
                style={{
                    display: 'grid',
                    gridTemplateColumns: `repeat(${level.cols}, 42px)`,
                    gap: 4,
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

export default function AdminGeneratorImport({ token }: { token: string }) {
    const [candidate, setCandidate] = useState<GeneratedLevel | null>(null);
    const [fileName, setFileName] = useState('');
    const [seed, setSeed] = useState(40);
    const [method, setMethod] = useState<GenerationMethod>('shuffle');
    const [template, setTemplate] = useState<TemplateFamily>('auto');
    const [candidateSeed, setCandidateSeed] = useState<number | null>(null);
    const [savedId, setSavedId] = useState<string | null>(null);
    const [busy, setBusy] = useState(false);
    const [error, setError] = useState('');
    function clearCandidate() {
        setCandidate(null);
        setSavedId(null);
        setCandidateSeed(null);
        setFileName('');
        setError('');
    }

    async function generateDemo(requestedSeed = seed) {
        setCandidate(null);
        setSavedId(null);
        setCandidateSeed(null);
        setError('');
        setBusy(true);

        try {
            if (!localAdminProxy && !token.trim()) {
                throw new Error('Önce üstteki admin token alanını doldur.');
            }
            if (!localAdminProxy && !apiBase) {
                throw new Error('VITE_ORBIT_API_BASE_URL tanımlı değil.');
            }
            if (!Number.isInteger(requestedSeed) || requestedSeed < 0 || requestedSeed > 1_000_000) {
                throw new Error('Seed 0 ile 1000000 arasında tam sayı olmalı.');
            }

            const base = localAdminProxy ? '' : apiBase;
            const adminHeaders: Record<string, string> = localAdminProxy
                ? {}
                : { 'X-Orbit-Admin-Token': token.trim() };

            const params = new URLSearchParams({
                seed: String(requestedSeed), method, template,
            });
            const generatedResponse = await fetch(
                `${base}/api/admin/levels/generate-demo?${params}`,
                { headers: adminHeaders }
            );

            if (!generatedResponse.ok) {
                const problem = await generatedResponse.json().catch(() => null) as
                    { message?: string; code?: string } | null;

                throw new Error(
                    problem?.message ||
                    problem?.code ||
                    `Aday üretilemedi (HTTP ${generatedResponse.status}).`
                );
            }

            const generated = await generatedResponse.json() as GeneratedLevel;

            const validationResponse = await fetch(
                `${base}/api/admin/levels/validate`,
                {
                    method: 'POST',
                    headers: {
                        ...adminHeaders,
                        'Content-Type': 'application/json',
                    },
                    body: JSON.stringify(generated),
                }
            );

            if (!validationResponse.ok) {
                const problem = await validationResponse.json().catch(() => null) as
                    { message?: string; code?: string } | null;

                throw new Error(
                    problem?.message ||
                    problem?.code ||
                    `Aday doğrulanamadı (HTTP ${validationResponse.status}).`
                );
            }

            const validation = await validationResponse.json() as {
                valid: boolean;
            };

            if (!validation.valid) {
                throw new Error('Backend adayı geçerli bulmadı.');
            }

            setCandidate(generated);
            setCandidateSeed(requestedSeed);
            setFileName(`Seed ${requestedSeed} ile üretildi`);
        } catch (cause) {
            setError(cause instanceof Error ? cause.message : 'Aday üretilemedi.');
        } finally {
            setBusy(false);
        }
    }
    async function saveCandidate() {
        if (!candidate || savedId) return;

        setBusy(true);
        setError('');

        try {
            if (!localAdminProxy && !token.trim()) {
                throw new Error('Önce üstteki admin token alanını doldur.');
            }
            if (!localAdminProxy && !apiBase) {
                throw new Error('VITE_ORBIT_API_BASE_URL tanımlı değil.');
            }

            const {
                langCode, schemaVersion, templateId, cols, rows,
                cells, words, solution, start, par, budget,
            } = candidate;

            const body = {
                langCode,
                schemaVersion,
                templateId,
                cols,
                rows,
                cells,
                words,
                solution,
                start,
                par,
                budget,
                difficulty: difficultyFor(candidate),
                wordListVersion: candidateSeed === null ? 'imported-json' : 'mixed-v3-demo',
                seed: candidateSeed,
            };

            const headers: Record<string, string> = {
                'Content-Type': 'application/json',
            };
            if (!localAdminProxy) {
                headers['X-Orbit-Admin-Token'] = token.trim();
            }

            const response = await fetch(
                `${localAdminProxy ? '' : apiBase}/api/admin/levels/standby`,
                {
                    method: 'POST',
                    headers,
                    body: JSON.stringify(body),
                }
            );

            if (!response.ok) {
                const problem = await response.json().catch(() => null) as
                    { message?: string; code?: string } | null;

                throw new Error(
                    problem?.message ||
                    problem?.code ||
                    `Yedek bölüm kaydedilemedi (HTTP ${response.status}).`
                );
            }

            const saved = await response.json() as { id: string };
            setSavedId(saved.id);
        } catch (cause) {
            setError(cause instanceof Error ? cause.message : 'Kayıt başarısız.');
        } finally {
            setBusy(false);
        }
    }
    async function loadFile(event: ChangeEvent<HTMLInputElement>) {
        const file = event.target.files?.[0];
        event.target.value = '';
        if (!file) return;

        setCandidate(null);
        setSavedId(null);
        setCandidateSeed(null);
        setError('');
        setBusy(true);

        try {
            if (!localAdminProxy && !token.trim()) {
                throw new Error('Önce üstteki admin token alanını doldur.');
            }
            if (!localAdminProxy && !apiBase) {
                throw new Error('VITE_ORBIT_API_BASE_URL tanımlı değil.');
            }
            if (file.size > 32_000) {
                throw new Error('Aday JSON dosyası 32 KB sınırını aşıyor.');
            }

            const parsed = JSON.parse(await file.text()) as GeneratedLevel;

            const response = await fetch(
                `${localAdminProxy ? '' : apiBase}/api/admin/levels/validate`,
                {
                    method: 'POST',
                    headers: {
                        ...(localAdminProxy
                            ? {}
                            : { 'X-Orbit-Admin-Token': token.trim() }),
                        'Content-Type': 'application/json',
                    },
                    body: JSON.stringify(parsed),
                }
            );

            if (!response.ok) {
                const problem = await response.json().catch(() => null) as
                    { message?: string; code?: string } | null;

                throw new Error(
                    problem?.message ||
                    problem?.code ||
                    `Backend doğrulaması başarısız (HTTP ${response.status}).`
                );
            }

            const result = await response.json() as { valid: boolean };
            if (!result.valid) {
                throw new Error('Backend adayı geçerli bulmadı.');
            }

            setCandidate(parsed);
            setFileName(file.name);
        } catch (cause) {
            setError(cause instanceof Error ? cause.message : 'Dosya okunamadı.');
        } finally {
            setBusy(false);
        }
    }

    return (
        <section className="admin-card" aria-label="Bölüm üretimi">
            <div className="admin-section-head">
                <h2>Yeni bölüm üret</h2>
                <span>{busy ? 'Üretiliyor ve doğrulanıyor…' : '1 · Üret ve incele'}</span>
            </div>

            <p className="admin-hint">
                Tahta biçimi kelimelerin yerini ve sayısını belirler. Üretim yöntemi yalnızca
                başlangıç harflerini değiştirir. Aynı seed ve aynı seçenekler her zaman aynı
                adayı üretir.
            </p>

            <div
                className="admin-fields admin-fields--compact"
                style={{
                    display: 'grid',
                    gridTemplateColumns: 'repeat(auto-fit, minmax(220px, 1fr))',
                    gap: 16,
                    alignItems: 'start',
                }}
            >
                <label>
                    1. Tahta biçimi
                    <select value={template} disabled={busy}
                            onChange={event => {
                                clearCandidate();
                                setTemplate(event.target.value as TemplateFamily);
                            }}>
                        {templateOptions.map(option =>
                            <option key={option.value} value={option.value}>
                                {option.label}
                            </option>
                        )}
                    </select>
                    <small style={{ display: 'block', marginTop: 7 }}>
                        {templateOptions.find(option => option.value === template)?.detail}
                    </small>
                </label>

                <label>
                    2. Başlangıç harfleri
                    <select value={method} disabled={busy}
                            onChange={event => {
                                clearCandidate();
                                setMethod(event.target.value as GenerationMethod);
                            }}>
                        <option value="shuffle">Harfleri karıştır</option>
                        <option value="cycles">Harf döngüsü</option>
                        <option value="target">Hedefli dizilim</option>
                    </select>
                    <small style={{ display: 'block', marginTop: 7 }}>
                        {methodDescriptions[method]}
                    </small>
                </label>

                <label>
                    3. Varyasyon numarası (seed)
                    <input
                        type="number"
                        min="0"
                        max="1000000"
                        value={seed}
                        disabled={busy}
                        onChange={event => {
                            clearCandidate();
                            setSeed(Number(event.target.value));
                        }}
                    />
                    <small style={{ display: 'block', marginTop: 7 }}>
                        Başka bir sayı başka bir aday üretir.
                    </small>
                </label>
            </div>

            {template !== 'auto' && (
                <p className="admin-hint" role="note">
                    Şu an yalnızca <strong>{templateOptions.find(option =>
                    option.value === template)?.label}</strong> biçimi üretilecek.
                    Farklı şekiller için “Otomatik: farklı biçimler”i seç.
                </p>
            )}

            <div style={{ display: 'flex', flexWrap: 'wrap', gap: 10, marginTop: 18 }}>
                <button type="button" className="admin-action"
                        style={{ width: 'auto' }} disabled={busy}
                        onClick={() => void generateDemo()}>
                    {busy ? 'Üretiliyor…' : 'Bu ayarlarla üret'}
                </button>
                <button type="button" className="admin-action admin-action--secondary"
                        style={{ width: 'auto' }} disabled={busy}
                        onClick={() => {
                            const nextSeed = seed >= 1_000_000 ? 0 : seed + 1;
                            setSeed(nextSeed);
                            void generateDemo(nextSeed);
                        }}>
                    {template === 'auto'
                        ? 'Yeni tahta dene (seed +1)'
                        : 'Aynı biçimde yeni örnek üret (seed +1)'}
                </button>
            </div>

            <details style={{ marginTop: 22 }}>
                <summary style={{ cursor: 'pointer', fontWeight: 600 }}>
                    Elimdeki aday.json dosyasını yükle
                </summary>
                <p className="admin-hint">
                    Daha önce hazırladığın JSON dosyası da aynı doğrulamadan geçer.
                </p>
                <input type="file" accept=".json,application/json"
                       disabled={busy} onChange={event => void loadFile(event)}
                       aria-label="Generator adayını seç" />
            </details>

            {error && <p role="alert" className="admin-errors">{error}</p>}

            {candidate && (
                <div style={{ marginTop: 20 }}>
                    <p className="admin-ready">
                        Aday doğrulandı · {fileName}. Bu yalnızca önizleme; henüz yayımlanmadı.
                    </p>
                    <p className="admin-hint">
                        {templateOptions.find(option =>
                                candidate.templateId.startsWith(`${option.value}-`))?.label
                            ?? candidate.templateId}
                        {' · '}{candidate.cols} × {candidate.rows} tahta
                        {' · '}{candidate.cells.length} harf
                        {' · '}{candidate.words.length} kelime
                        {' · '}kelime uzunlukları: {candidate.words.map(word => word.cells.length).join(', ')}
                    </p>
                    <p className="admin-hint">
                        <strong>Par {candidate.par}:</strong> çözüme gereken en az takas.
                        {' '}<strong>Hamle hakkı {candidate.budget}:</strong> oyuncunun kullanabileceği
                        toplam takas.
                    </p>

                    <div style={{ display: 'flex', flexWrap: 'wrap', gap: 32 }}>
                        <PreviewBoard
                            level={candidate}
                            letters={candidate.start}
                            title="Başlangıç"
                        />
                        <PreviewBoard
                            level={candidate}
                            letters={candidate.solution}
                            title="Çözüm"
                        />
                    </div>

                    <p className="admin-hint" style={{ marginTop: 16 }}>
                        Kelimeler: {candidate.words.map(word =>
                        `${word.dir === 'H' ? 'Yatay' : 'Dikey'} ` +
                        word.cells.map(id => candidate.solution[id]).join('')
                    ).join(' · ')}
                    </p>
                    <button
                        type="button"
                        className="admin-action"
                        style={{ width: 'auto' }}
                        disabled={busy || !!savedId}
                        onClick={() => void saveCandidate()}
                    >
                        {savedId ? '2 · Yedek kaydedildi' : '2 · Yedek olarak kaydet'}
                    </button>

                    {savedId && (
                        <p className="admin-ready" role="status">
                            Yedek kaydedildi (kimlik: {savedId}). 3 · Aşağıdaki Yedek bölümler
                            listesinden onaylayıp yayın tarihini seç.
                        </p>
                    )}
                </div>
            )}
        </section>
    );
}
