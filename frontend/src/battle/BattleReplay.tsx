import { useEffect, useRef, useState } from 'react';
import Board from '../game/components/Board.tsx';
import type { CellState } from '../game/game.ts';
import type { BattleTurnEvent, BattleView } from './battleApi.ts';

export type ReplayEvent = BattleTurnEvent & {
  lettersAfter: string[];
  statesAfter: CellState[];
  scoresAfter: number[];
};

export function availableReplayEvents(match: BattleView): ReplayEvent[] {
  const size = match.board?.cells.length;
  if (match.status !== 'FINISHED' || !size) return [];
  return (match.turnHistory ?? []).filter((event): event is ReplayEvent =>
    Array.isArray(event.lettersAfter) && event.lettersAfter.length === size
    && Array.isArray(event.statesAfter) && event.statesAfter.length === size
    && Array.isArray(event.scoresAfter) && event.scoresAfter.length === 2);
}

export default function BattleReplay({ match, events, busy, onClose, onRematch, onSearch }: {
  match: BattleView;
  events: ReplayEvent[];
  busy: boolean;
  onClose: () => void;
  onRematch: () => void;
  onSearch: () => void;
}) {
  const [selected, setSelected] = useState(events.length - 1);
  const [autoPlay, setAutoPlay] = useState(false);
  const closeButton = useRef<HTMLButtonElement>(null);
  const event = events[selected];
  const opponent = match.opponentUsername === 'Orbit Bot' ? 'Orbit Bot'
    : match.opponentUsername ? `@${match.opponentUsername}` : 'Rakip';

  useEffect(() => { closeButton.current?.focus(); }, []);
  useEffect(() => {
    if (!autoPlay) return;
    const timer = window.setTimeout(() => {
      if (selected >= events.length - 1) {
        setAutoPlay(false);
      } else {
        setSelected(selected + 1);
      }
    }, 1100);
    return () => window.clearTimeout(timer);
  }, [autoPlay, selected, events.length]);
  useEffect(() => {
    const onKeyDown = (key: KeyboardEvent) => {
      if (key.key === 'Escape') onClose();
      if (key.key === 'ArrowLeft') { setAutoPlay(false); setSelected(value => Math.max(0, value - 1)); }
      if (key.key === 'ArrowRight') {
        setAutoPlay(false); setSelected(value => Math.min(events.length - 1, value + 1));
      }
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, [events.length, onClose]);

  if (!event || !match.board) return null;
  const maxPoints = Math.max(1, ...events.map(item => item.points));
  const highlighted = event.from != null && event.to != null
    ? [event.from, event.to] : [];
  const actor = event.seat === match.yourSeat ? 'Sen' : opponent;

  return <div className={`battle-replay battle-replay--seat-${event.seat}`} role="dialog" aria-modal="true" aria-labelledby="battle-replay-title">
    <div className="battle-replay-inner">
      <header className="battle-replay-header">
        <button ref={closeButton} type="button" onClick={onClose} aria-label="Maç sonucuna dön">←</button>
        <h2 id="battle-replay-title">Maç Özeti</h2>
        <span aria-hidden="true" />
      </header>

      <div className="battle-replay-score" aria-label="Seçilen hamleden sonraki skor">
        {[match.yourSeat, 1 - match.yourSeat].map(seat => <div key={seat}
          className={`battle-replay-player battle-replay-player--seat-${seat} ${event.seat === seat ? 'battle-replay-player--selected' : ''}`}>
          <span>{seat === match.yourSeat ? 'Sen' : opponent}</span>
          <strong>{event.scoresAfter[seat]}</strong>
        </div>)}
      </div>

      <section className="battle-replay-board" aria-label={`${selected + 1}. olay sonrası tahta`}>
        <Board level={match.board} letters={event.lettersAfter} serverStates={event.statesAfter}
          selected={null} highlightCells={highlighted} reveal />
      </section>

      <section className="battle-replay-card" aria-label="Seçilen hamlenin ayrıntıları">
        <div className="battle-replay-card-head">
          <strong>{event.kind === 'LETTER_JOKER' ? `Harf jokeri · ${event.turn}. tur`
            : event.kind === 'TIMEOUT' ? `${event.turn}. tur · Süre doldu`
              : `${event.turn}. hamle`} · {actor}</strong>
          <div className="battle-replay-nav">
            <button type="button" aria-label="Önceki hamle" disabled={selected === 0}
              onClick={() => { setAutoPlay(false); setSelected(selected - 1); }}>‹</button>
            <button type="button" aria-label="Sonraki hamle" disabled={selected === events.length - 1}
              onClick={() => { setAutoPlay(false); setSelected(selected + 1); }}>›</button>
          </div>
        </div>
        <div className="battle-replay-card-score">
          <span>{event.kind === 'TIMEOUT' ? 'Süre doldu' : `${event.letters} yeni doğru harf`}</span>
          <strong>+{event.points}</strong>
        </div>
        <div className="battle-replay-chips">
          {event.completedWords.map((word, index) => <span key={`${word}-${index}`}>{word} tamamlandı</span>)}
          {event.speedBonus > 0 && <span>+{event.speedBonus} hız bonusu</span>}
          {!event.completedWords.length && event.speedBonus === 0 &&
            <span>Bu hamlede kelime tamamlanmadı</span>}
        </div>
      </section>

      <nav className="battle-replay-timeline" aria-label="Hamle zaman çizelgesi">
        <button type="button" className="battle-replay-play"
          aria-label={autoPlay ? 'Oynatmayı durdur' : 'Hamleleri oynat'}
          onClick={() => {
            if (!autoPlay && selected === events.length - 1) setSelected(0);
            setAutoPlay(value => !value);
          }}>{autoPlay ? 'Ⅱ' : '▶'}</button>
        <div className="battle-replay-steps">
          {events.map((item, index) => <button key={`${index}-${item.turn}`} type="button"
            className={`battle-replay-step battle-replay-step--seat-${item.seat}`}
            aria-current={index === selected ? 'step' : undefined}
            aria-label={`${index + 1}. olay, ${item.points} puan, ${item.seat === match.yourSeat ? 'sen' : opponent}`}
            onClick={() => { setAutoPlay(false); setSelected(index); }}>
            <small>+{item.points}</small>
            <span style={{ height: `${Math.max(8, Math.round(item.points / maxPoints * 40))}px` }} />
            <b>{index + 1}</b>
          </button>)}
        </div>
      </nav>

      <div className="battle-replay-actions">
        <button type="button" disabled={busy} onClick={onRematch}>Tekrar oyna</button>
        <button type="button" disabled={busy} onClick={onSearch}>Yeni rakip ara</button>
      </div>
    </div>
  </div>;
}
