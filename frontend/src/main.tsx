import React from 'react';
import { createRoot } from 'react-dom/client';
import App from './game/App.tsx';
import AdminApp from './admin/AdminApp.tsx';
import './styles.css';
import './print-theme.css';

createRoot(document.getElementById('root')!).render(
  <React.StrictMode>
    {window.location.pathname === '/admin' || window.location.pathname === '/admin/'
      ? <AdminApp /> : <App />}
  </React.StrictMode>,
);
