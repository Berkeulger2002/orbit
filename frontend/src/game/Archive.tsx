import { useEffect, useMemo, useRef, useState } from 'react';
import { getArchive, type ArchiveDay, type Session } from '../api.ts';

type Props = {
  session: Session | null;
  sessionError: string;
  onClose: () => void;
  onChoose: (day: ArchiveDay) => void;
  onToday: () => void;
};

function addDays(iso: string, count: number): string {
  const date = new Date(`${iso}T12:00:00Z`);
  date.setUTCDate(date.getUTCDate() + count);
  return date.toISOString().slice(0, 10);
}

function mondayOf(iso: string): string {
  const day = new Date(`${iso}T12:00:00Z`).getUTCDay();
  return addDays(iso, -(day === 0 ? 6 : day - 1));
}

const longDate = (iso: string) => new Intl.DateTimeFormat('tr-TR', {
  day: 'numeric', month: 'long', year: 'numeric', timeZone: 'UTC',
}).format(new Date(`${iso}T12:00:00Z`));
const shortDate = (iso: string) => new Intl.DateTimeFormat('tr-TR', {
  day: 'numeric', month: 'short', timeZone: 'UTC',
}).format(new Date(`${iso}T12:00:00Z`));

function statusLabel(status: ArchiveDay['status']): string {
  if (status === 'SOLVED' || status === 'SOLVED_EXTRA') return '✓ Çözüldü';
  if (status === 'LOST') return '× Hamle bitti';
  if (status === 'PLAYING') return '◐ Devam ediyor';
  return '○ Başlanmadı';
}

export default function Archive({ session, sessionError, onClose, onChoose, onToday }: Props) {
  const [today, setToday] = useState('');
  const [days, setDays] = useState<ArchiveDay[]>([]);
  const [loading, setLoading] = useState(!!session);
  const [error, setError] = useState('');
  const [week, setWeek] = useState(0);
  const [filter, setFilter] = useState<'all' | 'unsolved'>('all');
  const closeButton = useRef<HTMLButtonElement>(null);

  useEffect(() => {
    closeButton.current?.focus();
    const previous = document.body.style.overflow;
    document.body.style.overflow = 'hidden';
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'Escape') onClose();
    };
    document.addEventListener('keydown', onKeyDown);
    return () => {
      document.body.style.overflow = previous;
      document.removeEventListener('keydown', onKeyDown);
    };
  }, [onClose]);

  useEffect(() => {
    if (!session) return;
    let cancelled = false;
    setLoading(true);
    getArchive(session).then(response => {
      if (cancelled) return;
      setToday(response.today);
      setDays(response.days);
      setLoading(false);
    }).catch(cause => {
      if (cancelled) return;
      setError(cause instanceof Error ? cause.message : 'Arşiv yüklenemedi.');
      setLoading(false);
    });
    return () => { cancelled = true; };
  }, [session?.userId, session?.token]);

  const dayMap = useMemo(() => new Map(days.map(day => [day.date, day])), [days]);
  const weekStart = today ? addDays(mondayOf(today), week * 7) : '';
  const slots = weekStart ? Array.from({ length: 7 }, (_, index) => addDays(weekStart, index)) : [];
  const firstWeek = days.length ? mondayOf(days[days.length - 1].date) : weekStart;
  const visible = slots.filter(date => date <= today && (filter === 'all' ||
    ['NOT_STARTED', 'PLAYING'].includes(dayMap.get(date)?.status || 'NOT_STARTED')));

  return <div className="modal-backdrop tutorial-backdrop archive-backdrop" onMouseDown={event => {
    if (event.target === event.currentTarget) onClose();
  }}>
    <section className="tutorial archive-dialog" role="dialog" aria-modal="true" aria-labelledby="archive-title">
      <header className="tutorial-header">
        <span className="tutorial-kicker">ORBIT / BASKI ARŞİVİ</span>
        <button ref={closeButton} className="tutorial-close" type="button" aria-label="Arşivi kapat" onClick={onClose}>×</button>
      </header>
      <div className="archive-content">
        <h2 id="archive-title">Geçmiş oyunlar</h2>
        <p>Önceki günlerin tamamlanmamış bölümlerini açıp çözebilirsin.</p>
        {sessionError ? <p role="alert" className="archive-error">{sessionError}</p>
          : !session ? <p role="status">Oyuncu oturumu açılıyor…</p> : loading ? <p role="status">Arşiv yükleniyor…</p>
          : error ? <p role="alert" className="archive-error">{error}</p> : <>
            <div className="archive-toolbar">
              <div role="group" aria-label="Arşiv filtresi" className="archive-filters">
                <button type="button" className={filter === 'all' ? 'active' : ''} aria-pressed={filter === 'all'} onClick={() => setFilter('all')}>Tümü</button>
                <button type="button" className={filter === 'unsolved' ? 'active' : ''} aria-pressed={filter === 'unsolved'} onClick={() => setFilter('unsolved')}>Oynanacaklar</button>
              </div>
              <button type="button" className="archive-today" onClick={onToday}>Bugün</button>
            </div>
            {days.length ? <>
              <div className="archive-week">
                <button type="button" aria-label="Önceki hafta" disabled={weekStart <= firstWeek} onClick={() => setWeek(value => value - 1)}>←</button>
                <strong>{shortDate(weekStart)} – {longDate(addDays(weekStart, 6))}</strong>
                <button type="button" aria-label="Sonraki hafta" disabled={week === 0} onClick={() => setWeek(value => value + 1)}>→</button>
              </div>
              {visible.length ? <div className="archive-days">{visible.map(date => {
                const item = dayMap.get(date);
                const completed = item?.status === 'SOLVED' || item?.status === 'SOLVED_EXTRA'
                  || item?.status === 'LOST';
                return <button type="button" key={date} disabled={!item || completed}
                  className={`archive-day ${date === today ? 'archive-day--today' : ''}`}
                  onClick={() => { if (item) onChoose(item); }}>
                  <span>{new Intl.DateTimeFormat('tr-TR', { weekday: 'long', timeZone: 'UTC' }).format(new Date(`${date}T12:00:00Z`))}</span>
                  <strong>{shortDate(date)}</strong>

                  <em>{item ? statusLabel(item.status) : 'Yayınlanmadı'}</em>
                </button>;
              })}</div> : <p className="archive-empty">Bu haftada oynanacak bölüm yok.</p>}
            </> : <p className="archive-empty">Henüz yayınlanmış bölüm bulunamadı.</p>}
          </>}
      </div>
    </section>
  </div>;
}
