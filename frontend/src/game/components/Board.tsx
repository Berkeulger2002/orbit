import { useLayoutEffect, useRef } from 'react';
import type * as React from 'react';
import { computeStates, type CellState, type Level } from '../game.ts';
import type { WordWave } from '../gameFlow.ts';

export default function Board({
                                  level,
                                  letters,
                                  selected,
                                  onCell,
                                  reveal = false,
                                  wave = null,
                                  swapped = null,
                                  highlightCells,
                                  guideCells,
                                  serverStates,
                                  hintedWordId = null,
                                  showHint = false,
                                  hintPicker = false,
                                  reserveHintSpace = false,
                                  onHintWord,
                              }: {
    level: Level | (Pick<Level, 'cols' | 'rows' | 'cells' | 'words'> & { solution?: never });
    letters: string[];
    selected: number | null;
    onCell?: (id: number) => void;
    reveal?: boolean;
    wave?: WordWave | null;
    swapped?: { sequence: string | number; cells: readonly number[] } | null;
    highlightCells?: readonly number[];
    guideCells?: readonly number[];
    serverStates?: CellState[];
    hintedWordId?: number | null;
    showHint?: boolean;
    hintPicker?: boolean;
    reserveHintSpace?: boolean;
    onHintWord?: (wordId: number) => void;
}) {
    const boardRef = useRef<HTMLDivElement>(null);
    const hintOffset = hintPicker || reserveHintSpace ? 1 : 0;
    const states = serverStates ?? computeStates(level as Level, letters);
    const hintedWord = showHint ? level.words.find(word => word.id === hintedWordId) : null;
    const hintStart = hintedWord ? level.cells[hintedWord.cells[0]] : null;
    const occupied = new Set(
        level.cells.map(cell => `${cell.x}:${cell.y}`)
    );

    useLayoutEffect(() => {
        const board = boardRef.current;
        if (!board || !swapped || swapped.cells.length !== 2) return;
        if (window.matchMedia('(prefers-reduced-motion: reduce)').matches) return;

        const [idA, idB] = swapped.cells;
        const a = board.querySelector<HTMLElement>(`[data-cell-id="${idA}"]`);
        const b = board.querySelector<HTMLElement>(`[data-cell-id="${idB}"]`);
        if (!a || !b) return;

        const dx = b.offsetLeft - a.offsetLeft;
        const dy = b.offsetTop - a.offsetTop;

        const options: KeyframeAnimationOptions = {
            duration: 460,
            easing: 'cubic-bezier(0.32, 0.72, 0, 1)',
            fill: 'none',
        };

        a.style.zIndex = '6';
        b.style.zIndex = '5';

        const animA = a.animate(
            [
                { translate: `${dx}px ${dy}px` },
                { translate: '0px 0px' },
            ],
            options
        );
        const animB = b.animate(
            [
                { translate: `${-dx}px ${-dy}px` },
                { translate: '0px 0px' },
            ],
            options
        );

        const clearZ = (el: HTMLElement) => {
            el.style.zIndex = '';
        };
        animA.onfinish = () => clearZ(a);
        animB.onfinish = () => clearZ(b);
        animA.oncancel = () => clearZ(a);
        animB.oncancel = () => clearZ(b);

        return () => {
            animA.cancel();
            animB.cancel();
        };
    }, [swapped?.sequence]);

    return (
        <div className="board-wrap">
            <div
                ref={boardRef}
                className={`board ${hintOffset ? 'board--hint-picker' : ''}`}
                role="group"
                aria-label={hintPicker ? 'Baykuş ipucu için satır veya sütun oku seç' : 'Harf bulmacası'}
                style={
                    {
                        '--cols': level.cols,
                        '--rows': level.rows,
                    } as React.CSSProperties
                }
            >
                {hintPicker && level.words.map(word => {
                    const first = level.cells[word.cells[0]];
                    const horizontal = word.dir === 'H';
                    const position = horizontal ? `${first.y + 1}. satır` : `${first.x + 1}. sütun`;
                    return <button key={`hint-${word.id}`} type="button"
                                   className="battle-hint-arrow"
                                   style={{ gridColumn: horizontal ? 1 : first.x + 2,
                                       gridRow: horizontal ? first.y + 2 : 1 }}
                                   disabled={!onHintWord}
                                   onClick={() => onHintWord?.(word.id)}
                                   aria-label={`${position}, ${word.cells.length} harf: Baykuş ipucunu göster`}
                                   title={`${position} · ${word.cells.length} harf`}>
                        <span aria-hidden="true">{horizontal ? '→' : '↓'}</span>
                    </button>;
                })}
                {Array.from(
                    { length: level.cols * level.rows },
                    (_, index) => {
                        const x = index % level.cols;
                        const y = Math.floor(index / level.cols);

                        return occupied.has(`${x}:${y}`) ? null : (
                            <span
                                key={`slot-${index}`}
                                className="print-empty-slot"
                                style={{
                                    gridColumn: x + 1 + hintOffset,
                                    gridRow: y + 1 + hintOffset,
                                }}
                                aria-hidden="true"
                            />
                        );
                    }
                )}

                {level.cells.map(cell => {
                    const state = states[cell.id];
                    const waveDelay = wave?.delays[cell.id];
                    const waveActive = waveDelay !== undefined;
                    const swapActive = swapped?.cells.includes(cell.id) ?? false;
                    const locked =
                        state === 'IN_PLACE' || reveal || !onCell ||
                        (guideCells !== undefined && !guideCells.includes(cell.id));

                    const label =
                        `${cell.y + 1}. satır ${cell.x + 1}. sütun, ` +
                        `${letters[cell.id]}, ` +
                        (state === 'IN_PLACE'
                            ? 'yerinde'
                            : state === 'IN_WORD'
                                ? 'kelimede'
                                : 'başka yerde');

                    return (
                        <button
                            key={`${cell.id}-${waveActive ? `wave-${wave?.sequence}` : ''}-${swapActive ? `swap-${swapped?.sequence}` : ''}`}
                            data-cell-id={cell.id}
                            className={
                                `cell cell--${state.toLowerCase()} ` +
                                `${selected === cell.id ? 'cell--selected' : ''} ` +
                                `${guideCells?.includes(cell.id) ? 'cell--guided' : ''} ` +
                                `${waveActive ? 'cell--word-wave' : ''} ` +
                                `${swapActive ? 'cell--swapped' : ''} ` +
                                `${highlightCells?.includes(cell.id) ? 'cell--replay-highlight' : ''} ` +
                                `${hintedWord?.cells.includes(cell.id) ? 'cell--hinted' : ''}`
                            }
                            style={
                                {
                                    gridColumn: cell.x + 1 + hintOffset,
                                    gridRow: cell.y + 1 + hintOffset,
                                    '--word-wave-delay': `${waveDelay ?? 0}ms`,
                                } as React.CSSProperties
                            }
                            type="button"
                            disabled={locked}
                            onClick={() => onCell?.(cell.id)}
                            aria-label={label}
                            aria-pressed={selected === cell.id}
                        >
              <span className="cell-letter">
                {letters[cell.id]}
              </span>

                            <span
                                className="cell-marker"
                                aria-hidden="true"
                            >
                {state === 'IN_PLACE'
                    ? '✓'
                    : state === 'IN_WORD'
                        ? '='
                        : '·'}
              </span>
                        </button>
                    );
                })}
                {hintedWord && hintStart && <span className="battle-hint-outline"
                                                  style={{
                                                      gridColumn: hintedWord.dir === 'H'
                                                          ? `${hintStart.x + 1 + hintOffset} / span ${hintedWord.cells.length}` : hintStart.x + 1 + hintOffset,
                                                      gridRow: hintedWord.dir === 'V'
                                                          ? `${hintStart.y + 1 + hintOffset} / span ${hintedWord.cells.length}` : hintStart.y + 1 + hintOffset,
                                                  }} aria-hidden="true" />}
            </div>
        </div>
    );
}
