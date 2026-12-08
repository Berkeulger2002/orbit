import { useState } from 'react';
import { applySwap, canSwap, computeStates, isSolved, type Level } from '../game/game.ts';

export default function AdminCandidatePlay({ level }: { level: Level }) {
  const [letters, setLetters] = useState<string[]>(level.start);
  const [selected, setSelected] = useState<number | null>(null);
  const [moves, setMoves] = useState(0);
  const positions = new Map(level.cells.map(cell => [`${cell.x}:${cell.y}`, cell.id]));
  const states = computeStates(level, letters);
  const solved = isSolved(level, letters);

  function choose(id: number) {
    if (solved || moves >= level.budget) return;
    if (selected === null) { setSelected(id); return; }
    if (selected === id) { setSelected(null); return; }
    if (!canSwap(level, letters, selected, id)) { setSelected(id); return; }
    setLetters(applySwap(letters, selected, id));
    setMoves(count => count + 1);
    setSelected(null);
  }

  return <div className="admin-candidate-play">
    <p>{solved ? 'Çözüldü!' : moves >= level.budget ? 'Hamle hakkı bitti.'
      : `${level.budget - moves} hamle kaldı.`}</p>
    <div style={{ display: 'grid', gridTemplateColumns: `repeat(${level.cols}, 42px)`, gap: 4 }}>
      {Array.from({ length: level.cols * level.rows }, (_, index) => {
        const id = positions.get(`${index % level.cols}:${Math.floor(index / level.cols)}`);
        return id === undefined ? <span key={index} /> : <button key={index}
          type="button" onClick={() => choose(id)} aria-pressed={selected === id}
          aria-label={`${id + 1}. hücre ${letters[id]}`}
          style={{ width: 42, height: 42, border: selected === id ? '3px solid #eb7a57' : '1px solid #327481',
            background: states[id] === 'IN_PLACE' ? '#b6e1d8'
              : states[id] === 'IN_WORD' ? '#f8e3a6' : '#e5f2f1',
            fontWeight: 700 }}>{letters[id]}</button>;
      })}
    </div>
    <button type="button" onClick={() => {
      setLetters(level.start); setMoves(0); setSelected(null);
    }}>Yeniden başlat</button>
  </div>;
}
