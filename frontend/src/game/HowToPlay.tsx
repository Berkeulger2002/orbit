import { useEffect, useRef, useState } from 'react';

type Props = { onClose: () => void };

const cross = [
  { letter: 'M', column: 2, row: 1 },
  { letter: 'K', column: 1, row: 2 },
  { letter: 'A', column: 2, row: 2 },
  { letter: 'L', column: 3, row: 2 },
  { letter: 'E', column: 4, row: 2 },
  { letter: 'S', column: 2, row: 3 },
  { letter: 'A', column: 2, row: 4 },
];

export default function HowToPlay({ onClose }: Props) {
  const [page, setPage] = useState(0);
  const [picked, setPicked] = useState<number | null>(null);
  const [completed, setCompleted] = useState(false);
  const closeButton = useRef<HTMLButtonElement>(null);

  useEffect(() => {
    closeButton.current?.focus();
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'Escape') onClose();
    };
    document.addEventListener('keydown', onKeyDown);
    return () => document.removeEventListener('keydown', onKeyDown);
  }, [onClose]);

  function choose(index: number) {
    if (completed) return;
    if (picked === null) { setPicked(index); return; }
    if (picked === index) { setPicked(null); return; }
    setPicked(null);
    setCompleted(true);
  }

  const titles = ['Kelimeleri tamamla', 'İşaretleri oku', 'Bir hamle dene'];

  return <div className="modal-backdrop tutorial-backdrop" onMouseDown={event => {
    if (event.target === event.currentTarget) onClose();
  }}>
    <section className="tutorial" role="dialog" aria-modal="true" aria-labelledby="tutorial-title">
      <header className="tutorial-header">
        <span className="tutorial-kicker"><span className="brand-mark" aria-hidden="true"><i /><i /><i /><i /></span> ORBIT / NASIL OYNANIR?</span>
        <button ref={closeButton} className="tutorial-close" type="button" aria-label="Anlatımı kapat" onClick={onClose}>×</button>
      </header>
      <div className="tutorial-content" key={page}>
        <div className="tutorial-count">ADIM {page + 1} / 3</div>
        <h2 id="tutorial-title">{titles[page]}</h2>
        {page === 0 && <>
          <p className="tutorial-lead">Harfleri yer değiştirerek yatay ve dikey kelimeleri oluştur.</p>
          <div className="tutorial-cross" role="img" aria-label="Yatay KALE ve dikey MASA kelimeleri A harfinde kesişiyor">
            {cross.map(({ letter, column, row }, index) =>
              <span key={index} className={index === 2 ? 'crossing' : ''}
                style={{ gridColumn: column, gridRow: row }}>{letter}</span>)}
          </div>
          <p className="tutorial-caption">Kelimeler ortak bir harfte kesişebilir. Tüm harfler doğru yere gelince bölüm çözülür.</p>
        </>}
        {page === 1 && <>
          <p className="tutorial-lead">Her taşın rengi ve işareti, harfin nereye ait olduğunu anlatır.</p>
          <div className="tutorial-clues">
            <div><span className="tutorial-tile tutorial-tile--place">A<i>✓</i></span><p><strong>Yerinde</strong><small>Doğru konumda. Bu harf kilitlenir.</small></p></div>
            <div><span className="tutorial-tile tutorial-tile--word">L<i>=</i></span><p><strong>Kelimede</strong><small>Bu kelimede var; yeri henüz doğru değil.</small></p></div>
            <div><span className="tutorial-tile tutorial-tile--else">M<i>·</i></span><p><strong>Başka yerde</strong><small>Tahtada başka bir konuma ait.</small></p></div>
          </div>
          <p className="tutorial-caption">Aynı harften birden fazla varsa işaretler her kopya için ayrı değerlendirilir.</p>
        </>}
        {page === 2 && <>
          <p className="tutorial-lead">Önce bir harfe, sonra değiştirmek istediğin ikinci harfe dokun.</p>
          <div className="tutorial-practice" role="group" aria-label="Deneme hamlesi">
            {[0, 1].map(index => <button type="button" key={index}
              className={`tutorial-tile ${completed ? 'tutorial-tile--place' : 'tutorial-tile--else'} ${picked === index ? 'tutorial-tile--picked' : ''}`}
              aria-pressed={picked === index} disabled={completed} onClick={() => choose(index)}>
              {completed ? ['M', 'A'][index] : ['A', 'M'][index]}
              {completed && <i>✓</i>}
            </button>)}
          </div>
          <p className="tutorial-feedback" aria-live="polite">{completed
            ? 'Güzel! Harfler yer değiştirdi ve ikisi de doğru konuma geçti.'
            : picked === null ? 'İlk harfi seç.' : 'Şimdi diğer harfe dokun.'}</p>
          {completed && <button className="tutorial-retry" type="button" onClick={() => { setCompleted(false); setPicked(null); }}>Yeniden dene</button>}
          <p className="tutorial-caption">Her değişim bir hamle harcar. Hamlelerin bitmeden tüm kelimeleri tamamla.</p>
        </>}
      </div>
      <footer className="tutorial-footer">
        <button type="button" className="tutorial-back" onClick={() => setPage(current => current - 1)} disabled={page === 0}>Geri</button>
        <div className="tutorial-progress" aria-label={`${page + 1}. adım, toplam 3 adım`}>
          {[0, 1, 2].map(index => <span key={index} className={index === page ? 'active' : ''} />)}
        </div>
        <button type="button" className="primary-button tutorial-next"
          onClick={() => page === 2 ? onClose() : setPage(current => current + 1)}>
          {page === 2 ? 'Oyuna geç' : 'İleri'}
        </button>
      </footer>
    </section>
  </div>;
}
