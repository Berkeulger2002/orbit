import { useEffect, useRef, useState } from 'react';
import { isDemo } from '../api.ts';
import { demoLevel } from '../demo/demoLevel.ts';
import { applySwap, canSwap, isSolved } from './game.ts';
import Board from './components/Board.tsx';
import { playCompletedWordSound } from './wordSound.ts';

type Props = { onClose: () => void };

const steps = [
  {
    title: 'İlk hamleni yap',
    instruction: 'Turuncu çerçeveli S ve L harflerine sırayla dokun.',
    pair: [3, 5],
    success: 'Harfler yer değiştirdi. Yeşil ✓, harfin doğru yerde olduğunu ve artık kilitlendiğini gösterir.',
  },
  {
    title: 'Bir kelimeyi tamamla',
    instruction: 'Şimdi E ve K harflerini değiştir. Yatay kelimeyi tamamlayacaksın.',
    pair: [1, 4],
    success: 'KALE tamamlandı! Sarı =, harfin kelimede olduğunu ama henüz doğru yerde olmadığını gösterir.',
  },
  {
    title: 'Bulmacayı bitir',
    instruction: 'Son olarak A ve M harflerini değiştir. Dikey kelimeyi de tamamla.',
    pair: [0, 6],
    success: 'MASA da tamamlandı. Tüm harfler yerinde; artık günün bulmacasına hazırsın!',
  },
] as const;

export default function HowToPlay({ onClose }: Props) {
  const [step, setStep] = useState(0);
  const [letters, setLetters] = useState([...demoLevel.start]);
  const [selected, setSelected] = useState<number | null>(null);
  const [done, setDone] = useState(false);
  const dialog = useRef<HTMLElement>(null);
  const nextButton = useRef<HTMLButtonElement>(null);
  const current = steps[step];

  useEffect(() => {
    if (done) nextButton.current?.focus();
    else dialog.current?.querySelector<HTMLButtonElement>('.cell--guided')?.focus();
  }, [step, done]);

  useEffect(() => {
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'Escape') onClose();
    };
    document.addEventListener('keydown', onKeyDown);
    return () => document.removeEventListener('keydown', onKeyDown);
  }, [onClose]);

  function choose(id: number) {
    if (done) return;
    if (selected === null) {
      setSelected(id);
      return;
    }
    setSelected(null);
    if (selected === id || !canSwap(demoLevel, letters, selected, id)) return;

    const next = applySwap(letters, selected, id);
    const completedWord = demoLevel.words.some(word =>
        word.cells.every(cell => next[cell] === demoLevel.solution[cell]) &&
        !word.cells.every(cell => letters[cell] === demoLevel.solution[cell]));
    if (completedWord) playCompletedWordSound();
    setLetters(next);
    setDone(true);
  }

  function advance() {
    if (!done) return;
    if (step === steps.length - 1) {
      if (isSolved(demoLevel, letters)) onClose();
      return;
    }
    setStep(step + 1);
    setDone(false);
    setSelected(null);
  }

  return <div className="modal-backdrop tutorial-backdrop">
    <section ref={dialog} className="tutorial tutorial--guided" role="dialog" aria-modal="true" aria-labelledby="tutorial-title">
      <header className="tutorial-header">
        <span className="tutorial-kicker">ORBIT / NASIL OYNANIR?</span>
        <button className="tutorial-skip" type="button" onClick={onClose}>Öğreticiyi geç</button>
      </header>

      <div className="tutorial-content tutorial-content--guided">
        <div className="tutorial-count">ADIM {step + 1} / {steps.length}</div>
        <h2 id="tutorial-title">{current.title}</h2>
        <p className="tutorial-lead">{current.instruction}</p>

        <div className="tutorial-board">
          <Board level={demoLevel} letters={letters} selected={selected}
            onCell={done ? undefined : choose}
            guideCells={done ? [] : current.pair} />
        </div>

        <p className="tutorial-feedback" aria-live="polite">
          {done ? current.success
            : selected === null ? 'Parlayan harflerden birini seç.'
              : 'Şimdi diğer parlayan harfe dokun.'}
        </p>

        <div className="tutorial-mini-legend" aria-label="Harf işaretleri">
          <span><i className="legend-dot legend-dot--place">✓</i> Yerinde</span>
          <span><i className="legend-dot legend-dot--word">=</i> Kelimede</span>
          <span><i className="legend-dot legend-dot--else">·</i> Başka yerde</span>
        </div>
        <p className="tutorial-caption">Her değişim bir hamle harcar. Koyu yeşil harfler kilitlidir.</p>
      </div>

      <footer className="tutorial-footer">
        <div className="tutorial-progress" aria-label={`${step + 1}. adım, toplam ${steps.length} adım`}>
          {steps.map((_, index) => <span key={index} className={index === step ? 'active' : ''} />)}
        </div>
        <button ref={nextButton} type="button" className="primary-button tutorial-next"
          disabled={!done} onClick={advance}>
          {step === steps.length - 1
            ? (isDemo ? 'Örnek oyuna geç' : 'Günün oyununa geç')
            : 'Devam et'}
        </button>
      </footer>
    </section>
  </div>;
}
