import { useEffect, useState } from 'react';
import { apiBase } from '../api.ts';

export type CalendarDay = {
  date: string;
  state: 'MISSING' | 'DRAFT' | 'APPROVED' | 'LIVE';
  puzzleId: number | null;
  revision: number | null;
};

const localProxy = import.meta.env.DEV
  && import.meta.env.VITE_ORBIT_ADMIN_PROXY === 'true';
const labels: Record<CalendarDay['state'], string> = {
  MISSING: 'Eksik', DRAFT: 'Taslak', APPROVED: 'Onaylı', LIVE: 'Yayında',
};

export default function AdminCalendar({ token, selectedDate, onSelect, refresh }: {
  token: string;
  selectedDate: string;
  onSelect: (day: CalendarDay) => void;
  refresh: number;
}) {
  const [days, setDays] = useState<CalendarDay[]>([]);
  const [error, setError] = useState('');

  useEffect(() => {
    if (!localProxy && !token.trim()) return;
    let cancelled = false;
    fetch(`${localProxy ? '' : apiBase}/api/admin/levels/calendar?lang=tr`, {
      headers: localProxy ? {} : { 'X-Orbit-Admin-Token': token.trim() },
    }).then(async response => {
      if (!response.ok) throw new Error(`Takvim yüklenemedi (HTTP ${response.status}).`);
      return response.json() as Promise<CalendarDay[]>;
    }).then(result => {
      if (cancelled) return;
      setDays(result);
      setError('');
      const current = result.find(day => day.date === selectedDate) ?? result[0];
      if (current) onSelect(current);
    }).catch(cause => {
      if (!cancelled) setError(cause instanceof Error ? cause.message : 'Takvim yüklenemedi.');
    });
    return () => { cancelled = true; };
  }, [token, refresh, onSelect]);

  return <section className="admin-panel" aria-label="Yayın takvimi">
    <h2>Yayın takvimi · Önümüzdeki 30 gün</h2>
    {error && <p role="alert" className="admin-errors">{error}</p>}
    <div className="admin-calendar">
      {days.map(day => <button type="button" key={day.date}
        className={selectedDate === day.date ? 'admin-calendar-selected' : ''}
        aria-pressed={selectedDate === day.date}
        onClick={() => onSelect(day)}>
        <strong>{day.date}</strong><span>{labels[day.state]}</span>
        {day.puzzleId != null && <small>#{day.puzzleId} · sürüm {day.revision}</small>}
      </button>)}
    </div>
  </section>;
}
