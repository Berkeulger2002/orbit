let context: AudioContext | null = null;

export function unlockBattleSound(): void {
  if (typeof window === 'undefined' || !window.AudioContext) return;
  try {
    context ??= new window.AudioContext();
    if (context.state === 'suspended') void context.resume().catch(() => {});
  } catch {
    // Ses erişimi engellense de maç devam eder.
  }
}

function tone(frequency: number, duration: number, delay = 0): void {
  if (!context || context.state !== 'running') return;
  const start = context.currentTime + delay;
  const oscillator = context.createOscillator();
  const gain = context.createGain();
  oscillator.type = 'sine';
  oscillator.frequency.setValueAtTime(frequency, start);
  gain.gain.setValueAtTime(0.0001, start);
  gain.gain.exponentialRampToValueAtTime(0.035, start + 0.015);
  gain.gain.exponentialRampToValueAtTime(0.0001, start + duration);
  oscillator.connect(gain).connect(context.destination);
  oscillator.start(start);
  oscillator.stop(start + duration);
}

export function playBattleTick(): void {
  tone(620, 0.09);
}

export function playBattleTurn(yourTurn: boolean): void {
  if (yourTurn) {
    tone(660, 0.13);
    tone(880, 0.14, 0.11);
    tone(1100, 0.2, 0.23);
  } else {
    tone(520, 0.15);
    tone(390, 0.2, 0.13);
  }
}
