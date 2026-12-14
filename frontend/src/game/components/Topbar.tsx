import { isDemo } from '../../api.ts';
import { closeHost, hostConfigured } from '../../host/bridge.ts';

function icon(name: 'close' | 'chart' | 'help' | 'archive') {
  if (name === 'close') {
    return <span aria-hidden="true">×</span>;
  }

  if (name === 'help') {
    return <span aria-hidden="true">?</span>;
  }

  if (name === 'archive') {
    return (
        <svg
            className="top-action-svg"
            viewBox="0 0 24 24"
            fill="none"
            stroke="currentColor"
            strokeWidth="1.8"
            strokeLinecap="round"
            strokeLinejoin="round"
            aria-hidden="true"
        >
          <rect x="3" y="5" width="18" height="16" rx="2" />
          <path d="M7 3v4M17 3v4M3 10h18M7 14h3M14 14h3M7 18h3" />
        </svg>
    );
  }

  return (
      <svg
          className="top-action-svg"
          viewBox="0 0 24 24"
          fill="none"
          stroke="currentColor"
          strokeWidth="1.8"
          strokeLinecap="round"
          strokeLinejoin="round"
          aria-hidden="true"
      >
        <path d="M3 21h18" />
        <rect x="4" y="13" width="4" height="7" rx="0.5" />
        <rect x="10" y="9" width="4" height="11" rx="0.5" />
        <rect x="16" y="4" width="4" height="16" rx="0.5" />
      </svg>
  );
}

export default function Topbar({ onOpenArchive, onOpenHelp, onOpenStats }: {
  onOpenArchive: () => void | Promise<void>;
  onOpenHelp: () => void;
  onOpenStats: () => void | Promise<void>;
}) {
  return (
        <header className="topbar">
          <div className="brand">
          <span
              className="brand-mark"
              aria-hidden="true"
          >
            <i />
            <i />
            <i />
            <i />
          </span>

            <span>
            orbit
            <span className="brand-period">
              .
            </span>
          </span>
          </div>

          <div className="top-actions">
            {import.meta.env.VITE_ORBIT_BATTLE_ENABLED === 'true' && !hostConfigured &&
              <a className="icon-button top-action-button" href="/battle"
                aria-label="Orbit Battle" title="Orbit Battle">
                <span aria-hidden="true">⚔</span>
                <span className="top-action-label">Battle</span>
              </a>}
            {hostConfigured && <button className="icon-button top-action-button"
              type="button" aria-label="Oyunu kapat" onClick={closeHost}>
              {icon('close')}
            </button>}
            {!isDemo && (
                <button
                    className="icon-button top-action-button"
                    type="button"
                    aria-label="Oyun arşivi"
                    title="Oyun arşivi"
                    onClick={() => void onOpenArchive()}
                >
                  {icon('archive')}
                  <span className="top-action-label">
                Arşiv
              </span>
                </button>
            )}

            <button
                className="icon-button top-action-button top-action-help"
                type="button"
                aria-label="Nasıl oynanır?"
                title="Nasıl oynanır?"
                onClick={() => onOpenHelp()}
            >
              {icon('help')}
              <span className="top-action-label">
              Nasıl oynanır
            </span>
            </button>

            <button
                className="icon-button top-action-button"
                type="button"
                aria-label="İstatistikler"
                title="İstatistikler"
                onClick={() => void onOpenStats()}
            >
              {icon('chart')}
              <span className="top-action-label">
              İstatistikler
            </span>
            </button>
          </div>
        </header>
  );
}
