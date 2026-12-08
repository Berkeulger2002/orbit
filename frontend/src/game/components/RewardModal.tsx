import { isDemo } from '../../api.ts';
import { hostConnected, hostPremium } from '../../host/bridge.ts';

export default function RewardModal({ onAccept, onDecline, busy }: {
  onAccept: () => void | Promise<void>;
  onDecline: () => void;
  busy: boolean;
}) {
  return (
            <div className="modal-backdrop reward-backdrop">
              <section className="modal reward-modal" role="dialog" aria-modal="true"
                  aria-labelledby="reward-title" aria-describedby="reward-description">
                <div className="reward-icon" aria-hidden="true">+3</div>
                <span className="reward-eyebrow">HAMLE HAKKI BİTTİ</span>
                <h2 id="reward-title">Bir şans daha?</h2>
                <p id="reward-description">
                  {isDemo ? 'Örnek oyuna' : 'Bu oyuna'} 3 hamle ekleyip kaldığın yerden devam edebilirsin.
                </p>
                <button type="button" className="primary-button reward-action"
                    onClick={() => void onAccept()} disabled={busy || (!isDemo && !hostConnected())} autoFocus>
                  {isDemo ? '+3 hamleyi dene' : hostPremium()
                    ? 'Premium ile +3 hamle kazan' : 'Reklam ile +3 hamle kazan'}
                </button>
                <button type="button" className="secondary-button reward-action"
                    disabled aria-disabled="true" title="Premium henüz kullanılabilir değil">
                  {hostPremium() ? 'Premium aktif' : 'Premium al'} <span className="reward-soon">{hostPremium() ? '✓' : 'Yakında'}</span>
                </button>
                {!isDemo && !hostConnected() && <p className="reward-footnote">Ek hamle için host uygulaması gerekir.</p>}
                <button type="button" className="reward-decline" onClick={onDecline} disabled={busy}>
                  Şimdilik bitir
                </button>
              </section>
            </div>
  );
}
