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
                 guideCells,
                 serverStates,
               }: {
  level: Level | (Pick<Level, 'cols' | 'rows' | 'cells' | 'words'> & { solution?: never });
  letters: string[];
  selected: number | null;
  onCell?: (id: number) => void;
  reveal?: boolean;
  wave?: WordWave | null;
  guideCells?: readonly number[];
  serverStates?: CellState[];
}) {
  const states = serverStates ?? computeStates(level as Level, letters);
  const occupied = new Set(
      level.cells.map(cell => `${cell.x}:${cell.y}`)
  );

  return (
      <div className="board-wrap">
        <div
            className="board"
            role="group"
            aria-label="Harf bulmacası"
            style={
              {
                '--cols': level.cols,
                '--rows': level.rows,
              } as React.CSSProperties
            }
        >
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
                          gridColumn: x + 1,
                          gridRow: y + 1,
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
                    key={
                      waveActive
                          ? `${cell.id}-wave-${wave?.sequence}`
                          : cell.id
                    }
                    className={
                        `cell cell--${state.toLowerCase()} ` +
                        `${selected === cell.id ? 'cell--selected' : ''} ` +
                        `${guideCells?.includes(cell.id) ? 'cell--guided' : ''} ` +
                        `${waveActive ? 'cell--word-wave' : ''}`
                    }
                    style={
                      {
                        gridColumn: cell.x + 1,
                        gridRow: cell.y + 1,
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
        </div>
      </div>
  );
}
