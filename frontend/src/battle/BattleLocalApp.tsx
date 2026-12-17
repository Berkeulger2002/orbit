import { useReducer } from 'react';
import Board from '../game/components/Board.tsx';
import { parseLevel } from '../game/game.ts';
import { completedWordWave, type WordWave } from '../game/gameFlow.ts';
import candidate from './local-level.json';
import './battle.css';
import {
  LOCAL_BATTLE_RULES, localWinner, playLocalMove, startLocalBattle,
  type LocalBattleState,
} from './localBattle.ts';

const level = parseLevel({
  ...candidate,
  puzzleId: 1,
  revision: 1,
  date: 'yerel-deneme',
  budget: LOCAL_BATTLE_RULES.maxTurns,
});

type ViewState = {
  battle: LocalBattleState;
  selected: number | null;
  notice: string;
  wordWave: WordWave | null;
  swapFlash: { sequence: number; cells: [number, number] } | null;
};
type Action = { type: 'CELL'; id: number } | { type: 'RESET' };

function reducer(view: ViewState, action: Action): ViewState {
  if (action.type === 'RESET') {
    const first = view.battle.firstPlayer === 0 ? 1 : 0;
    return { battle: startLocalBattle(level, first), selected: null,
      wordWave: null, swapFlash: null,
      notice: `Oyuncu ${first + 1} başlıyor. İki harfe dokun.` };
  }
  if (view.battle.finished) return view;
  if (view.selected === null) {
    return { ...view, selected: action.id,
      notice: 'Şimdi değiştirmek istediğin ikinci harfe dokun.' };
  }
  if (view.selected === action.id) {
    return { ...view, selected: null, notice: 'Seçim kaldırıldı.' };
  }

  const result = playLocalMove(level, view.battle, view.battle.turn,
    view.selected, action.id);
  if (!result.accepted) {
    return { ...view, selected: null,
      notice: 'Bu iki harf yer değiştiremez. Başka bir takas seç.' };
  }
  const award = result.state.lastAward!;
  const notice = result.state.finished
    ? 'Maç tamamlandı. Puanları karşılaştırın.'
    : award.points === 0
      ? `Harfler yer değiştirdi. Puan yok; sıra Oyuncu ${result.state.turn + 1}’de.`
      : `Oyuncu ${award.player + 1}: +${award.points} puan. Sıra Oyuncu ${result.state.turn + 1}’de.`;
  const delays = completedWordWave(level, view.battle.letters, result.state.letters);
  return { battle: result.state, selected: null, notice,
    wordWave: delays ? { sequence: result.state.turnsPlayed, delays } : null,
    swapFlash: { sequence: result.state.turnsPlayed,
      cells: [view.selected, action.id] } };
}

export default function BattleLocalApp() {
  const [view, dispatch] = useReducer(reducer, {
    battle: startLocalBattle(level),
    selected: null,
    notice: 'Oyuncu 1 başlıyor. İki harfe dokun.',
    wordWave: null,
    swapFlash: null,
  });
  const { battle, selected, notice } = view;
  const winner = localWinner(battle);
  const award = battle.lastAward;

  return (
    <div className="app-shell print-game battle-local">
      <div className="paper-texture" aria-hidden="true" />
      <header className="topbar battle-topbar">
        <a className="brand" href="/" aria-label="Tek oyunculu Orbit'e dön">
          orbit<span className="brand-period">.</span>
        </a>
        <div className="battle-header-actions">
          <span className="battle-local-badge">Yerel deneme</span>
          <a href="/">Tek oyunculu oyuna dön ↗</a>
        </div>
      </header>

      <main className="battle-layout">
        <div className="battle-heading">
          <span>İKİ OYUNCULU / AYNI CİHAZ</span>
          <h1>Orbit Battle</h1>
          <p>Bir takas yap, telefonu diğer oyuncuya ver. Yanlış takas da tahtada kalır.</p>
        </div>

        <section className="battle-board-panel" aria-label="Ortak oyun tahtası">
          <Board level={level} letters={battle.letters} selected={selected}
            wave={view.wordWave} swapped={view.swapFlash}
            onCell={battle.finished ? undefined : id => dispatch({ type: 'CELL', id })}
            reveal={!!battle.finished} />
        </section>

        <aside className="battle-sidebar" aria-label="Maç durumu">
          <div className="battle-scores">
            {battle.scores.map((score, player) => (
              <div key={player}
                className={`battle-score ${!battle.finished && battle.turn === player
                  ? 'battle-score--active' : ''}`}>
                <span>Oyuncu {player + 1}</span>
                <strong>{score}</strong>
                {!battle.finished && battle.turn === player && <small>Sıra sende</small>}
              </div>
            ))}
          </div>

          {award && (
            <div className="battle-award" key={battle.turnsPlayed} aria-live="polite">
              <strong>{award.points > 0 ? `+${award.points} puan` : '0 puan'}</strong>
              <span>{award.letters} yeni doğru harf · {award.words} tamamlanan kelime</span>
            </div>
          )}

          <div className="battle-turns">
            <span>Hamle</span>
            <strong>{battle.turnsPlayed} / {LOCAL_BATTLE_RULES.maxTurns}</strong>
          </div>
          <p className="battle-notice" aria-live="polite">{notice}</p>

          {battle.finished && (
            <div className="battle-result" role="status">
              <h2>{winner === null ? 'Berabere!' : `Oyuncu ${winner + 1} kazandı!`}</h2>
              <p>{battle.finished === 'SOLVED'
                ? 'Bulmaca çözüldü.' : 'Hamle sınırına ulaşıldı.'}</p>
              <button type="button" className="primary-button"
                onClick={() => dispatch({ type: 'RESET' })}>Yeniden oyna</button>
            </div>
          )}
          <p className="battle-prototype-note">
            Yerel prototip: tur saati ve çevrimiçi eşleşme sonraki aşamalarda eklenecek.
          </p>
        </aside>
      </main>
    </div>
  );
}
