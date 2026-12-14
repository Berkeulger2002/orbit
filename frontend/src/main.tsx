import React from 'react';
import { createRoot } from 'react-dom/client';
import App from './game/App.tsx';
import AdminApp from './admin/AdminApp.tsx';
import './styles.css';
import './print-theme.css';

const path = window.location.pathname;
const localBattle = import.meta.env.DEV &&
  (path === '/battle/local' || path === '/battle/local/');
const LocalBattleApp = import.meta.env.DEV
  ? React.lazy(() => import('./battle/BattleLocalApp.tsx'))
  : null;
const OnlineBattleApp = import.meta.env.DEV
  || import.meta.env.VITE_ORBIT_BATTLE_ENABLED === 'true'
  ? React.lazy(() => import('./battle/BattleOnlineApp.tsx'))
  : null;
const onlineBattle = OnlineBattleApp && (path === '/battle' || path === '/battle/');

createRoot(document.getElementById('root')!).render(
  <React.StrictMode>
    {path === '/admin' || path === '/admin/'
      ? <AdminApp /> : localBattle && LocalBattleApp
        ? <React.Suspense fallback={<p>Battle yükleniyor…</p>}><LocalBattleApp /></React.Suspense>
        : onlineBattle && OnlineBattleApp
          ? <React.Suspense fallback={<p>Battle yükleniyor…</p>}><OnlineBattleApp /></React.Suspense>
        : <App />}
  </React.StrictMode>,
);
