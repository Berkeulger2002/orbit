let audioContext: AudioContext | null = null;

export function playCompletedWordSound(): void {
  if (typeof window === 'undefined' || !window.AudioContext) return;

  try {
    const context = audioContext ??= new window.AudioContext();
    const play = () => {
      const start = context.currentTime;

      for (const [offset, frequency] of [[0, 660], [0.075, 880]]) {
        const oscillator = context.createOscillator();
        const volume = context.createGain();
        const at = start + offset;

        oscillator.type = 'sine';
        oscillator.frequency.setValueAtTime(frequency, at);
        volume.gain.setValueAtTime(0.0001, at);
        volume.gain.exponentialRampToValueAtTime(0.025, at + 0.012);
        volume.gain.exponentialRampToValueAtTime(0.0001, at + 0.14);
        oscillator.connect(volume).connect(context.destination);
        oscillator.start(at);
        oscillator.stop(at + 0.15);
      }
    };

    if (context.state === 'suspended') {
      void context.resume().then(play).catch(() => {});
    } else {
      play();
    }
  } catch {
    // Ses kullanılamasa da oyun devam eder.
  }
}
