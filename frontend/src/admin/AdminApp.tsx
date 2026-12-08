import { useCallback, useState } from 'react';
import './admin.css';
import AdminDashboard from './AdminDashboard.tsx';
import AdminGeneratorImport from './AdminGeneratorImport.tsx';
import AdminStandbyList from './AdminStandbyList.tsx';
import AdminWords from './AdminWords.tsx';
import AdminCalendar, { type CalendarDay } from './AdminCalendar.tsx';

const localAdminProxy = import.meta.env.DEV
  && import.meta.env.VITE_ORBIT_ADMIN_PROXY === 'true';

export default function AdminApp() {
  const [token, setToken] = useState('');
  const [section, setSection] = useState<'levels' | 'stats' | 'words'>('levels');
  const [selectedDay, setSelectedDay] = useState<CalendarDay | null>(null);
  const [calendarRefresh, setCalendarRefresh] = useState(0);
  const selectDay = useCallback((day: CalendarDay) => setSelectedDay(day), []);

  return <div className="admin-shell">
    <header className="admin-header">
      <div>
        <span className="admin-eyebrow">ORBIT / YÖNETİM</span>
        <h1>Orbit yönetimi</h1>
        <p>Günlük bölümleri ve kelime listesini yönet.</p>
      </div>
      <a href="/orbit-frontend/public">Oyuna dön ↗</a>
    </header>
    <main style={{ maxWidth: 1190, margin: '0 auto', padding: '0 24px 64px' }}>
      {!localAdminProxy && <label className="admin-token">
        Admin token
        <input type="password" autoComplete="off" value={token}
          placeholder="X-Orbit-Admin-Token"
          onChange={event => setToken(event.target.value)} />
      </label>}
      <nav className="admin-nav" aria-label="Yönetim sayfaları">
        <button type="button" aria-current={section === 'levels' ? 'page' : undefined}
          onClick={() => setSection('levels')}>Bölümler</button>
        <button type="button" aria-current={section === 'words' ? 'page' : undefined}
          onClick={() => setSection('words')}>Kelimeler</button>
        <button type="button" aria-current={section === 'stats' ? 'page' : undefined}
          onClick={() => setSection('stats')}>İstatistikler</button>
      </nav>
      {section === 'levels' ? <>
        <AdminCalendar token={token} selectedDate={selectedDay?.date ?? ''}
          onSelect={selectDay} refresh={calendarRefresh} />
        <AdminGeneratorImport token={token} selectedDay={selectedDay}
          onPublished={() => setCalendarRefresh(value => value + 1)} />
        <AdminStandbyList token={token} selectedDay={selectedDay}
          onPublished={() => setCalendarRefresh(value => value + 1)} />
      </> : section === 'stats' ? <AdminDashboard token={token} />
        : <AdminWords token={token} />}
    </main>
  </div>;
}
