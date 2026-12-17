import { useEffect, useState, type ChangeEvent } from 'react';
import { apiBase } from '../api.ts';
import AdminCandidatePlay from './AdminCandidatePlay.tsx';
import type { CalendarDay } from './AdminCalendar.tsx';

const localAdminProxy =
    import.meta.env.DEV && import.meta.env.VITE_ORBIT_ADMIN_PROXY === 'true';
const localGenerator = import.meta.env.DEV;
const stagingGenerator = import.meta.env.VITE_ORBIT_STAGING_GENERATOR === 'true';
const previousShapesKey = 'orbit:previous-candidate-shapes';

type Cell = { id: number; x: number; y: number };
type Word = { id: number; dir: 'H' | 'V'; cells: number[] };
type GenerationMethod = 'shuffle' | 'cycles' | 'target';

type GeneratedLevel = {
    id?: string;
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
    difficulty?: { avgTier: number; elsewhereAtStart: number; repeatedLetters: number };
    generation?: {
        wordListVersion: string;
        seed: number;
        method: GenerationMethod;
        generatorVersion: string;
        recentWordsExcluded: number;
        generatedAt: string;
        avgTier: number;
        words: string[];
    };
};
// Adayın başlangıç diziliminden kaydedilecek zorluk özetini hesaplar.
// Harfin kendi kelimesinde gerekip gerekmediğini ve tekrar eden harfleri sayar.
function difficultyFor(level: GeneratedLevel) {
    // Her kelimenin henüz doğru konuma gelmemiş çözüm harflerini çıkarır.
    const missing = level.words.map(word => {
        const counts = new Map<string, number>();

        for (const id of word.cells) {
            if (level.start[id] === level.solution[id]) continue;
            const letter = level.solution[id];
            counts.set(letter, (counts.get(letter) ?? 0) + 1);
        }

        return counts;
    });

    // Yanlış konumdaki başlangıç harfinin ait olduğu kelimede gerekip
    // gerekmediğini kontrol eder; gerekmiyorsa "başka yerde" sayar.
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

    // Aynı çözüm harfinin birden fazla kullanılmasının sayısını bulur.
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
        avgTier: level.generation?.avgTier ?? 0,
        elsewhereAtStart: elsewhere,
        repeatedLetters: repeated,
    };
}
// Hücre koordinatlarını kare ızgaraya yerleştirip başlangıç veya çözüm
// harflerini gösteren, yalnızca önizleme amaçlı tahtayı çizer.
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

// Ayrı komutla üretilen JSON adayını doğrular, önizler ve yedeğe kaydeder.
export default function AdminGeneratorImport({ token, selectedDay, onPublished }: {
    token: string;
    selectedDay: CalendarDay | null;
    onPublished: () => void;
}) {
    const [candidate, setCandidate] = useState<GeneratedLevel | null>(null);
    const [candidates, setCandidates] = useState<GeneratedLevel[]>([]);
    const [previousShapes, setPreviousShapes] = useState<number[][][]>(() => {
        try {
            const stored = JSON.parse(sessionStorage.getItem(previousShapesKey) || '[]');
            return Array.isArray(stored) ? stored as number[][][] : [];
        } catch {
            return [];
        }
    });
    const [generationDate, setGenerationDate] = useState(() => {
        const tomorrow = new Date(Date.now() + 24 * 60 * 60 * 1000);
        return new Intl.DateTimeFormat('en-CA', {
            timeZone: 'Europe/Istanbul', year: 'numeric', month: '2-digit', day: '2-digit',
        }).format(tomorrow);
    });
    const [fileName, setFileName] = useState('');
    const [savedId, setSavedId] = useState<string | null>(null);
    const [busy, setBusy] = useState(false);
    const [error, setError] = useState('');
    const [message, setMessage] = useState('');
    const [playing, setPlaying] = useState(false);

    useEffect(() => {
        if (!selectedDay) return;
        setGenerationDate(selectedDay.date);
        setCandidate(null);
        setCandidates([]);
        setSavedId(null);
        setPlaying(false);
        let cancelled = false;
        const headers: Record<string, string> = localAdminProxy
            ? {} : { 'X-Orbit-Admin-Token': token.trim() };
        if (localAdminProxy || token.trim()) {
            fetch(`${localAdminProxy ? '' : apiBase}/api/admin/levels/candidates?date=${selectedDay.date}`,
                { headers })
                .then(async response => {
                    if (!response.ok) throw new Error(`Günün adayları alınamadı (HTTP ${response.status}).`);
                    return response.json() as Promise<GeneratedLevel[]>;
                }).then(items => {
                    if (cancelled || items.length === 0) return;
                    const prepared = items.map(item => ({ ...item, date: selectedDay.date,
                        puzzleId: item.puzzleId || 1, revision: item.revision || 1,
                        generation: undefined }));
                    setCandidates(prepared);
                    setCandidate(prepared[0]);
                    setFileName(`${selectedDay.date} · kayıtlı aday 1`);
                }).catch(cause => {
                    if (!cancelled) setError(cause instanceof Error ? cause.message : 'Adaylar alınamadı.');
                });
        }
        return () => { cancelled = true; };
    }, [selectedDay?.date]);

    function adminHeaders(): Record<string, string> {
        if (!localAdminProxy && !token.trim()) throw new Error('Önce admin token gir.');
        if (!localAdminProxy && !apiBase) throw new Error('VITE_ORBIT_API_BASE_URL tanımlı değil.');
        return localAdminProxy ? {} : { 'X-Orbit-Admin-Token': token.trim() };
    }

    async function generateCandidates() {
        const currentShapes = candidates.map(level => level.cells.map(cell => [cell.x, cell.y]));
        const excludedShapes = [...previousShapes, ...currentShapes].slice(-12);
        setBusy(true);
        setError('');
        setCandidate(null);
        setCandidates([]);
        setSavedId(null);
        try {
            const params = new URLSearchParams({
                date: generationDate,
                variation: crypto.randomUUID(),
                excludeShapes: JSON.stringify(excludedShapes),
            });
            const response = await fetch(
                `${localGenerator ? '' : apiBase}${localGenerator ? '/__orbit-local/generate' : '/api/admin/levels/generate'}?${params}`,
                { method: 'POST', headers: localGenerator ? {} : adminHeaders() }
            );
            const data = await response.json() as GeneratedLevel[] | { message?: string };
            if (!response.ok) {
                throw new Error(!Array.isArray(data) && data.message
                    ? data.message : `Aday üretilemedi (HTTP ${response.status}).`);
            }
            if (!Array.isArray(data) || data.length === 0) {
                throw new Error('Üretici aday döndürmedi.');
            }
            const shapes = data.map(level => level.cells.map(cell => [cell.x, cell.y]));
            const recentShapes = [...excludedShapes, ...shapes].slice(-12);
            setPreviousShapes(recentShapes);
            try {
                sessionStorage.setItem(previousShapesKey, JSON.stringify(recentShapes));
            } catch {
                // Oturum depolaması kapalıysa aynı sekmede state yeterlidir.
            }
            setCandidates(data);
            setCandidate(data[0]);
            setFileName(`${generationDate} · aday 1`);
            setPlaying(false);
        } catch (cause) {
            setError(cause instanceof Error ? cause.message : 'Aday üretilemedi.');
        } finally {
            setBusy(false);
        }
    }

    async function loadFile(event: ChangeEvent<HTMLInputElement>) {
        const file = event.target.files?.[0];
        event.target.value = '';
        if (!file) return;
        setBusy(true);
        setError('');
        setCandidate(null);
        setCandidates([]);
        setSavedId(null);
        try {
            const headers = adminHeaders();
            if (file.size > 32_000) throw new Error('Aday JSON dosyası 32 KB sınırını aşıyor.');
            const parsed = JSON.parse(await file.text()) as GeneratedLevel;
            const response = await fetch(`${localAdminProxy ? '' : apiBase}/api/admin/levels/validate`, {
                method: 'POST',
                headers: { ...headers, 'Content-Type': 'application/json' },
                body: JSON.stringify({ ...parsed, generation: undefined }),
            });
            if (!response.ok) {
                const problem = await response.json().catch(() => null) as { message?: string } | null;
                throw new Error(problem?.message || `Aday doğrulanamadı (HTTP ${response.status}).`);
            }
            setCandidate(parsed);
            setFileName(file.name);
            setGenerationDate(parsed.date);
            setPlaying(false);
        } catch (cause) {
            setError(cause instanceof Error ? cause.message : 'Aday yüklenemedi.');
        } finally {
            setBusy(false);
        }
    }

    async function saveCandidate() {
        if (!candidate || savedId) return;
        setBusy(true);
        setError('');
        try {
            const headers = adminHeaders();
            const { langCode, schemaVersion, templateId, cols, rows,
                cells, words, solution, start, par, budget } = candidate;
            const body = {
                langCode, schemaVersion, templateId, cols, rows,
                cells, words, solution, start, par, budget,
                difficulty: difficultyFor(candidate),
                wordListVersion: candidate.generation?.wordListVersion ?? 'imported-json',
                seed: candidate.generation?.seed ?? null,
                generation: candidate.generation ? {
                    method: candidate.generation.method,
                    generatorVersion: candidate.generation.generatorVersion,
                    recentWordsExcluded: candidate.generation.recentWordsExcluded,
                    generatedAt: candidate.generation.generatedAt,
                    targetDate: candidate.date,
                } : null,
            };
            const response = await fetch(`${localAdminProxy ? '' : apiBase}/api/admin/levels/standby`, {
                method: 'POST',
                headers: { ...headers, 'Content-Type': 'application/json' },
                body: JSON.stringify(body),
            });
            if (!response.ok) {
                const problem = await response.json().catch(() => null) as { message?: string } | null;
                throw new Error(problem?.message || `Yedek kaydedilemedi (HTTP ${response.status}).`);
            }
            const saved = await response.json() as { id: string };
            setSavedId(saved.id);
        } catch (cause) {
            setError(cause instanceof Error ? cause.message : 'Kayıt başarısız.');
        } finally {
            setBusy(false);
        }
    }

    async function publishCandidate() {
        if (!candidate || savedId) return;
        setBusy(true);
        setError('');
        setMessage('');
        try {
            const headers = adminHeaders();
            const { langCode, schemaVersion, templateId, cols, rows,
                cells, words, solution, start, par, budget } = candidate;
            const body = {
                langCode, schemaVersion, templateId, cols, rows,
                cells, words, solution, start, par, budget,
                difficulty: difficultyFor(candidate),
                wordListVersion: candidate.generation?.wordListVersion ?? 'imported-json',
                seed: candidate.generation?.seed ?? null,
                generation: candidate.generation ? {
                    method: candidate.generation.method,
                    generatorVersion: candidate.generation.generatorVersion,
                    recentWordsExcluded: candidate.generation.recentWordsExcluded,
                    generatedAt: candidate.generation.generatedAt,
                    targetDate: candidate.date,
                } : null,
            };
            const response = await fetch(`${localAdminProxy ? '' : apiBase}/api/admin/levels/${candidate.id ? 'publish-standby' : 'publish-candidate'}`, {
                method: 'POST',
                headers: { ...headers, 'Content-Type': 'application/json' },
                body: JSON.stringify({ date: generationDate,
                    emergency: selectedDay?.state === 'LIVE',
                    ...(candidate.id ? { standbyId: candidate.id } : { candidate: body }) }),
            });
            if (!response.ok) {
                const problem = await response.json().catch(() => null) as { message?: string } | null;
                throw new Error(problem?.message || `Yayınlanamadı (HTTP ${response.status}).`);
            }
            const published = await response.json() as { date: string; puzzleId: number; revision: number };
            setMessage(`${published.date} yayımlandı · bölüm ${published.puzzleId} · sürüm ${published.revision}`);
            setCandidate(null);
            setCandidates([]);
            onPublished();
        } catch (cause) {
            setError(cause instanceof Error ? cause.message : 'Yayın başarısız.');
        } finally {
            setBusy(false);
        }
    }

    return <section className="admin-panel" aria-label="Bölüm adayı">
        <h2>Yeni bölüm oluştur</h2>
        {(localGenerator || stagingGenerator) && <div>
            <label>Yayın tarihi
                <input type="date" value={generationDate} disabled={busy}
                       onChange={event => setGenerationDate(event.target.value)} />
            </label>
            <button type="button" className="admin-action" style={{ width: 'auto', marginLeft: 12 }}
                    disabled={busy || !generationDate} onClick={() => void generateCandidates()}>
                {busy ? 'Üretiliyor…' : 'Yeni üç aday üret'}
            </button>
        </div>}
        {candidates.length > 0 && <div style={{ marginTop: 16, display: 'flex', gap: 8, flexWrap: 'wrap' }}>
            {candidates.map((item, index) => <button key={index} type="button"
                disabled={busy} aria-pressed={candidate === item}
                onClick={() => {
                    setCandidate(item);
                    setSavedId(null);
                    setPlaying(false);
            setFileName(`${generationDate} · aday ${index + 1}`);
                }}>Aday {index + 1} · par {item.par} · {item.words.map(word =>
                    word.cells.map(id => item.solution[id]).join('')).join(', ')}</button>)}
        </div>}
        <p className="admin-hint">Hazır JSON adayını da yükleyebilirsin. Terminal: <code>.venv/bin/python generator/cli.py generate --from YYYY-AA-GG --days 1</code></p>
        <label>Aday JSON
            <input type="file" accept=".json,application/json" disabled={busy}
                   onChange={event => void loadFile(event)} />
        </label>
        {error && <p role="alert" className="admin-errors">{error}</p>}
        {message && <p role="status" className="admin-ready">{message}</p>}
        {candidate && <div style={{ marginTop: 20 }}>
            <p className="admin-ready">{fileName} doğrulandı. Aday henüz yayımlanmadı.</p>
            <p className="admin-hint">{candidate.templateId} · {candidate.cols} × {candidate.rows} · {candidate.cells.length} hücre · par {candidate.par} · hak {candidate.budget}</p>
            <p className="admin-hint">Zorluk: ortalama kelime seviyesi {(candidate.difficulty?.avgTier ?? difficultyFor(candidate).avgTier).toFixed(2)} · başka yerde harf {candidate.difficulty?.elsewhereAtStart ?? difficultyFor(candidate).elsewhereAtStart} · tekrar eden harf {candidate.difficulty?.repeatedLetters ?? difficultyFor(candidate).repeatedLetters}</p>
            {candidate.generation && <p className="admin-hint">
                Kelime listesi: {candidate.generation.wordListVersion} · Seed: {candidate.generation.seed} · Ortalama seviye: {candidate.generation.avgTier.toFixed(2)}
            </p>}
            <div style={{ display: 'flex', flexWrap: 'wrap', gap: 32 }}>
                <PreviewBoard level={candidate} letters={candidate.start} title="Başlangıç" />
                <PreviewBoard level={candidate} letters={candidate.solution} title="Çözüm" />
            </div>
            <p className="admin-hint">Kelimeler: {candidate.words.map(word =>
                word.cells.map(id => candidate.solution[id]).join('')).join(' · ')}</p>
            <button type="button" disabled={busy} onClick={() => setPlaying(value => !value)}>
                {playing ? 'Oynamayı kapat' : 'Adayı oyna'}
            </button>
            {playing && <AdminCandidatePlay key={fileName} level={candidate} />}
            <button type="button" className="admin-action" style={{ width: 'auto', marginLeft: 8 }}
                    disabled={busy || !!savedId || candidate.date !== generationDate}
                    onClick={() => void publishCandidate()}>
                {selectedDay?.state === 'LIVE' ? 'Bugünün bölümünü değiştir' : 'Bu adayı yayımla'}
            </button>
            <button type="button" className="admin-action" style={{ width: 'auto' }}
                    disabled={busy || !!savedId} onClick={() => void saveCandidate()}>
                {savedId ? 'Yedek kaydedildi' : 'Yedek olarak kaydet'}
            </button>
        </div>}
    </section>;
}
