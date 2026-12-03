import type { Session } from '../api.ts';

type SafeArea = { top: number; right: number; bottom: number; left: number };
export type HostContext = {
  playerId: string;
  token: string;
  premium: boolean;
  theme: 'light' | 'dark';
  safeArea: SafeArea;
};

const origin = (import.meta.env.VITE_ORBIT_HOST_ORIGIN as string | undefined) || '';
let context: HostContext | null = null;
const waiting = new Set<(value: HostContext) => void>();
const ads = new Map<string, (proof: string | null) => void>();

export const hostConfigured = !!origin;
export const hostConnected = () => context !== null;
export const hostUserId = () => context ? `host:${context.playerId}` : null;
export const hostPremium = () => context?.premium ?? false;

function send(type: string, details: Record<string, unknown> = {}) {
  if (origin && typeof window !== 'undefined' && window.parent !== window) {
    window.parent.postMessage({ type, ...details }, origin);
  }
}

export function hostEvent(type: 'ORBIT_GAME_STARTED' | 'ORBIT_GAME_FINISHED',
    details: Record<string, unknown>) {
  send(type, details);
}

export function closeHost() { send('ORBIT_CLOSE'); }
export function showEndAd(date: string, outcome: string) {
  if (context?.premium) return;
  send('ORBIT_AD_REQUEST', { placement: 'end_game', date, outcome,
    requestId: crypto.randomUUID() });
}

export function hostSession(): Promise<Session> {
  if (!origin) return Promise.reject(Error('Host yapılandırılmadı.'));
  if (context) return Promise.resolve(toSession(context));
  send('ORBIT_READY');
  return new Promise((resolve, reject) => {
    const done = (value: HostContext) => { clearTimeout(timeout); waiting.delete(done); resolve(toSession(value)); };
    const timeout = setTimeout(() => {
      waiting.delete(done);
      reject(Error('Host oyuncu bilgisi gelmedi.'));
    }, 10_000);
    waiting.add(done);
  });
}

function toSession(value: HostContext): Session {
  const expiresAt = Number(value.token.split('.')[2]);
  return { userId: `host:${value.playerId}`, token: value.token,
    expiresAt: new Date(expiresAt * 1000).toISOString() };
}

export function requestRewardedAd(date: string, revision: number): Promise<string> {
  if (!context) return Promise.reject(Error('Reklam için host bağlantısı gerekli.'));
  const requestId = crypto.randomUUID();
  send('ORBIT_AD_REQUEST', { placement: 'extra_moves', date, revision,
    premium: context.premium, requestId });
  return new Promise((resolve, reject) => {
    const timeout = setTimeout(() => {
      ads.delete(requestId);
      reject(Error('Reklam yanıtı alınamadı.'));
    }, 60_000);
    ads.set(requestId, proof => {
      clearTimeout(timeout);
      if (proof) resolve(proof);
      else reject(Error('Reklam tamamlanmadı.'));
    });
  });
}

if (origin && typeof window !== 'undefined') {
  window.addEventListener('message', event => {
    if (event.source !== window.parent || event.origin !== origin
      || !event.data || typeof event.data !== 'object') return;
    const data = event.data as Record<string, unknown>;
    if (data.type === 'ORBIT_CONTEXT'
      && typeof data.playerId === 'string'
      && /^[A-Za-z0-9_-]{1,80}$/.test(data.playerId)
      && typeof data.token === 'string'
      && /^host\.[A-Za-z0-9_-]+\.\d+\.[A-Za-z0-9_-]+$/.test(data.token)
      && Number(data.token.split('.')[2]) * 1000 > Date.now()
      && Number(data.token.split('.')[2]) * 1000 < Date.now() + 86_400_000) {
      const safe = data.safeArea as Partial<SafeArea> | undefined;
      context = { playerId: data.playerId, token: data.token,
        premium: data.premium === true,
        theme: data.theme === 'dark' ? 'dark' : 'light',
        safeArea: { top: safe?.top ?? 0, right: safe?.right ?? 0,
          bottom: safe?.bottom ?? 0, left: safe?.left ?? 0 } };
      document.documentElement.dataset.orbitTheme = context.theme;
      for (const [side, value] of Object.entries(context.safeArea)) {
        document.documentElement.style.setProperty(`--orbit-safe-${side}`,
          `${Math.max(0, Math.min(100, Number(value) || 0))}px`);
      }
      for (const done of waiting) done(context);
      waiting.clear();
    }
    if (data.type === 'ORBIT_AD_RESULT' && typeof data.requestId === 'string') {
      const done = ads.get(data.requestId);
      ads.delete(data.requestId);
      done?.(data.rewarded === true && typeof data.proof === 'string' ? data.proof : null);
    }
  });
  send('ORBIT_READY');
}
