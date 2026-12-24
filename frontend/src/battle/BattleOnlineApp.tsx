import { useCallback, useEffect, useLayoutEffect, useMemo, useRef, useState } from 'react';
import Board from '../game/components/Board.tsx';
import { completedWordWaveFromStates, withSession,
  type WordWave } from '../game/gameFlow.ts';
import type { Session } from '../api.ts';
import { acceptBattleInvite, BATTLE_CHAT_PRESETS, BATTLE_EMOTES, battleLobby, battleMove, battleSocketUrl,
  cancelBattleInvite, cancelBattleSearch, currentBattle, declineBattleInvite,
  inviteBattlePlayer, requestBattleRematch, resignBattle, searchBattle, setBattleUsername,
  useBattleLetterJoker, useBattleOwl,
  type BattleChatPresetId, type BattleEmoteId, type BattleLobby, type BattleView } from './battleApi.ts';
import { remainingBattleSeconds } from './battleClock.ts';
import { battlePollDelay } from './battlePollPolicy.ts';
import { acceptBattleView } from './acceptBattleView.ts';
import BattleReplay, { availableReplayEvents } from './BattleReplay.tsx';
import { playBattleTick, playBattleTurn, unlockBattleSound } from './battleSound.ts';
import './battle.css';

type ReceivedBattleView = BattleView & { receivedAt: number };

function newMoveId(): string {
  if (crypto.randomUUID) return crypto.randomUUID();
  const bytes = crypto.getRandomValues(new Uint8Array(16));
  bytes[6] = (bytes[6] & 0x0f) | 0x40;
  bytes[8] = (bytes[8] & 0x3f) | 0x80;
  const hex = Array.from(bytes, byte => byte.toString(16).padStart(2, '0')).join('');
  return `${hex.slice(0, 8)}-${hex.slice(8, 12)}-${hex.slice(12, 16)}-${hex.slice(16, 20)}-${hex.slice(20)}`;
}

export default function BattleOnlineApp() {
  const [session, setSession] = useState<Session | null>(null);
  const [match, setMatch] = useState<ReceivedBattleView | null>(null);
  const [lobby, setLobby] = useState<BattleLobby | null>(null);
  const [usernameInput, setUsernameInput] = useState('');
  const [opponentInput, setOpponentInput] = useState('');
  const [notice, setNotice] = useState('');
  const [visibleAwardKey, setVisibleAwardKey] = useState<string | null>(null);
  const [selected, setSelected] = useState<number | null>(null);
  const [wordWave, setWordWave] = useState<WordWave | null>(null);
  const [swapFlash, setSwapFlash] = useState<{
    sequence: string; cells: number[] } | null>(null);
  const previousBoard = useRef<BattleView | null>(null);
  const [jokerMode, setJokerMode] = useState<'owl' | 'letter' | null>(null);
  const [hintOpen, setHintOpen] = useState(true);
  const [replayOpen, setReplayOpen] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const [clock, setClock] = useState(Date.now());
  const [soundEnabled, setSoundEnabled] = useState(true);
  const [emoteOpen, setEmoteOpen] = useState(false);
  const [activeReaction, setActiveReaction] = useState<{
    key: string; seat: number; label: string; kind: 'emote' | 'chat' } | null>(null);
  const [emoteCooldown, setEmoteCooldown] = useState(false);
  const socketRef = useRef<WebSocket | null>(null);
  const activeMatchId = useRef<string | null>(null);
  const lastTurn = useRef<string | null>(null);
  const lastTick = useRef<string | null>(null);
  const matchStatus = useRef<BattleView['status'] | null>(null);
  const lastRefreshAt = useRef(0);
  const refreshRunning = useRef<Promise<void> | null>(null);
  const refreshQueued = useRef(false);
  const lastReplayMatchId = useRef<string | null>(null);

  const accept = useCallback((view: BattleView | null) => {
    const received = view && { ...view, receivedAt: Date.now() };
    setMatch(previous => acceptBattleView(previous, received));
  }, []);

  const refresh = useCallback((): Promise<void> => {
    if (refreshRunning.current) {
      refreshQueued.current = true;
      return refreshRunning.current;
    }
    const run = async () => {
      do {
        refreshQueued.current = false;
        lastRefreshAt.current = Date.now();
        try {
          const result = await withSession(async ready => {
            const current = await currentBattle(ready);
            return { current, lobby: current?.status === 'ACTIVE'
                  ? null : await battleLobby(ready) };
          });
          setSession(result.session);
          accept(result.value.current);
          if (result.value.current?.status !== 'ACTIVE') setLobby(result.value.lobby);
        } catch (cause) {
          setError(cause instanceof Error ? cause.message : 'Maç durumu alınamadı.');
        }
      } while (refreshQueued.current);
    };
    const pending = run();
    refreshRunning.current = pending;
    void pending.finally(() => { refreshRunning.current = null; });
    return pending;
  }, [accept]);

  useEffect(() => { void refresh(); }, [refresh]);
  useEffect(() => { matchStatus.current = match?.status ?? null; }, [match?.status]);
  activeMatchId.current = match?.matchId ?? null;
  useEffect(() => { setSelected(null); }, [match?.matchId, match?.version]);
  useEffect(() => { setJokerMode(null); setHintOpen(true); }, [match?.matchId]);
  useEffect(() => { setEmoteOpen(false); setActiveReaction(null); }, [match?.matchId, match?.status]);
  useLayoutEffect(() => {
    const previous = previousBoard.current;
    previousBoard.current = match;
    if (!match || !previous || previous.matchId !== match.matchId) {
      setWordWave(null);
      setSwapFlash(null);
      return;
    }
    if (previous.version === match.version || !match.board) return;
    const changed = match.letters.flatMap((letter, id) =>
        letter !== previous.letters[id] ? [id] : []);
    setSwapFlash(changed.length ? {
      sequence: `${match.matchId}-${match.version}`, cells: changed,
    } : null);
    const delays = completedWordWaveFromStates(
        match.board.words, previous.states, match.states);
    setWordWave(delays ? { sequence: match.version, delays } : null);
  }, [match?.matchId, match?.version]);
  useEffect(() => {
    if (!wordWave) return;
    const timer = window.setTimeout(() => setWordWave(null), 1800);
    return () => window.clearTimeout(timer);
  }, [wordWave]);
  useEffect(() => {
    if (!activeReaction) return;
    const timer = window.setTimeout(() => setActiveReaction(null), 2500);
    return () => window.clearTimeout(timer);
  }, [activeReaction]);
  useEffect(() => {
    const timer = window.setInterval(() => setClock(Date.now()), 200);
    return () => window.clearInterval(timer);
  }, []);
  useEffect(() => {
    window.addEventListener('pointerdown', unlockBattleSound);
    window.addEventListener('keydown', unlockBattleSound);
    return () => {
      window.removeEventListener('pointerdown', unlockBattleSound);
      window.removeEventListener('keydown', unlockBattleSound);
    };
  }, []);

  useEffect(() => {
    if (!session) return;
    let stopped = false;
    let socketReady = false;
    let socket: WebSocket | null = null;
    let reconnectTimer: number | undefined;
    let retries = 0;
    const connect = () => {
      if (stopped) return;
      socket = new WebSocket(battleSocketUrl());
      socketRef.current = socket;
      socket.onopen = () => {
        retries = 0;
        socket?.send(JSON.stringify({ type: 'AUTH', token: session.token }));
      };
      socket.onmessage = event => {
        const data = JSON.parse(event.data as string) as {
          type: string; matchId?: string; seat?: number;
          emoteId?: BattleEmoteId; messageId?: BattleChatPresetId; at?: number;
        };
        if (data.type === 'READY') socketReady = true;
        if ((data.type === 'READY' || data.type === 'CHANGED') && !document.hidden) {
          void refresh();
        }
        if (data.type === 'emote.sent' && typeof data.seat === 'number' && data.emoteId) {
          const label = BATTLE_EMOTES.find(item => item.id === data.emoteId)?.label;
          if (label) setActiveReaction({ key: `${data.seat}-${data.at ?? Date.now()}`,
            seat: data.seat, label, kind: 'emote' });
        }
        if (data.type === 'chat.sent' && data.matchId === activeMatchId.current
            && typeof data.seat === 'number' && data.messageId) {
          const label = BATTLE_CHAT_PRESETS.find(item => item.id === data.messageId)?.label;
          if (label) setActiveReaction({ key: `${data.seat}-${data.at ?? Date.now()}`,
            seat: data.seat, label, kind: 'chat' });
        }
      };
      socket.onclose = () => {
        socketReady = false;
        if (socketRef.current === socket) socketRef.current = null;
        if (!stopped) {
          retries = Math.min(retries + 1, 5);
          reconnectTimer = window.setTimeout(connect, 500 * 2 ** retries);
        }
      };
    };
    connect();
    // WebSocket carries changes; polling only recovers missed events.
    const poll = window.setInterval(() => {
      if (!document.hidden && Date.now() - lastRefreshAt.current
          >= battlePollDelay(matchStatus.current, socketReady)) void refresh();
    }, 1000);
    const onVisible = () => {
      if (!document.hidden && Date.now() - lastRefreshAt.current >= 2000) {
        void refresh();
      }
    };
    document.addEventListener('visibilitychange', onVisible);
    window.addEventListener('online', onVisible);
    return () => {
      stopped = true;
      window.clearInterval(poll);
      window.clearTimeout(reconnectTimer);
      document.removeEventListener('visibilitychange', onVisible);
      window.removeEventListener('online', onVisible);
      socket?.close();
      if (socketRef.current === socket) socketRef.current = null;
    };
  }, [session?.token, refresh]);

  async function search() {
    if (busy) return;
    setBusy(true);
    setError('');
    try {
      const result = await withSession(searchBattle);
      setSession(result.session);
      accept(result.value);
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : 'Rakip araması başlatılamadı.');
    } finally { setBusy(false); }
  }

  async function action(task: () => Promise<void>, fallback: string) {
    if (busy) return;
    setBusy(true);
    setError('');
    setNotice('');
    try { await task(); }
    catch (cause) { setError(cause instanceof Error ? cause.message : fallback); }
    finally { setBusy(false); }
  }

  function saveUsername() {
    void action(async () => {
      const result = await withSession(ready =>
          setBattleUsername(ready, usernameInput));
      if (!result.value) throw new Error('Kullanıcı adı kaydedilemedi.');
      setSession(result.session);
      setUsernameInput('');
      await refresh();
      setNotice(`Kullanıcı adın: @${result.value.username}`);
    }, 'Kullanıcı adı kaydedilemedi.');
  }

  function sendInvite() {
    void action(async () => {
      const result = await withSession(ready =>
          inviteBattlePlayer(ready, opponentInput));
      if (!result.value) throw new Error('Maç isteği gönderilemedi.');
      setOpponentInput('');
      await refresh();
      setNotice(`@${result.value.toUsername} için maç isteği gönderildi.`);
    }, 'Maç isteği gönderilemedi.');
  }

  function respondToInvite(id: string, response: 'accept' | 'decline' | 'cancel') {
    void action(async () => {
      if (response === 'accept') {
        const result = await withSession(ready => acceptBattleInvite(ready, id));
        if (!result.value) throw new Error('Maç başlatılamadı.');
        accept(result.value);
      } else if (response === 'decline') {
        await withSession(ready => declineBattleInvite(ready, id));
      } else {
        await withSession(ready => cancelBattleInvite(ready, id));
      }
      await refresh();
      if (response === 'decline') setNotice('Maç isteği reddedildi.');
      if (response === 'cancel') setNotice('Maç isteği iptal edildi.');
    }, 'Maç isteği yanıtlanamadı.');
  }

  function rematch() {
    if (!match) return;
    void action(async () => {
      const result = await withSession(ready =>
          requestBattleRematch(ready, match.matchId));
      if (!result.value) throw new Error('Rövanş isteği gönderilemedi.');
      if (result.value.match) accept(result.value.match);
      await refresh();
      if (result.value.invite) setNotice('Aynı rakibe rövanş isteği gönderildi.');
    }, 'Rövanş isteği gönderilemedi.');
  }

  function resign() {
    if (!match || !window.confirm('Maçtan çekilirsen rakibin kazanır. Çekilmek istiyor musun?')) {
      return;
    }
    void action(async () => {
      const result = await withSession(ready => resignBattle(ready, match.matchId));
      if (!result.value) throw new Error('Maç bitirilemedi.');
      accept(result.value);
    }, 'Maçtan çıkılamadı.');
  }

  async function cancel() {
    if (busy) return;
    setBusy(true);
    try {
      await withSession(cancelBattleSearch);
      await refresh();
      setError('');
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : 'Arama iptal edilemedi.');
    } finally { setBusy(false); }
  }

  async function onCell(id: number) {
    if (!session || !match || busy || match.status !== 'ACTIVE'
        || match.turnSeat !== match.yourSeat) return;
    if (selected === null) { setSelected(id); return; }
    if (selected === id) { setSelected(null); return; }
    setSelected(null);
    setBusy(true);
    try {
      const result = await withSession(ready => battleMove(
          ready, match, selected, id, newMoveId()));
      setSession(result.session);
      accept(result.value);
      setError('');
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : 'Hamle gönderilemedi.');
      await refresh();
    } finally { setBusy(false); }
  }

  function owl(wordId: number) {
    if (!match) return;
    void action(async () => {
      const result = await withSession(ready => useBattleOwl(ready, match, wordId));
      if (!result.value) throw new Error('İpucu alınamadı.');
      accept(result.value);
      setJokerMode(null);
      setHintOpen(true);
      setNotice('');
    }, 'İpucu alınamadı.');
  }

  function letterJoker(target: number) {
    if (!match) return;
    void action(async () => {
      const result = await withSession(ready =>
          useBattleLetterJoker(ready, match, target));
      if (!result.value) throw new Error('Harf jokeri kullanılamadı.');
      accept(result.value);
      setJokerMode(null);
      setNotice('Doğru harf takasla yerine getirildi.');
    }, 'Harf jokeri kullanılamadı.');
  }

  function sendReaction(kind: 'emote' | 'chat', id: BattleEmoteId | BattleChatPresetId) {
    if (!match || !playing || emoteCooldown) return;
    const ws = socketRef.current;
    if (!ws || ws.readyState !== WebSocket.OPEN) return;
    ws.send(JSON.stringify(kind === 'emote'
      ? { type: 'emote.send', matchId: match.matchId, emoteId: id }
      : { type: 'chat.send', matchId: match.matchId, messageId: id }));
    setEmoteOpen(false);
    setEmoteCooldown(true);
    window.setTimeout(() => setEmoteCooldown(false), 3000);
  }

  const remaining = match ? remainingBattleSeconds(match.deadlineAt,
      match.serverNow, match.receivedAt, clock) : 0;
  const playing = match?.status === 'ACTIVE';
  const yourTurn = playing && match.turnSeat === match.yourSeat;
  const turnKey = playing ? `${match.matchId}:${match.turnSeat}:${match.turnsPlayed}` : null;
  useEffect(() => {
    if (!turnKey || !match) return;
    if (lastTurn.current !== turnKey) {
      lastTurn.current = turnKey;
      if (soundEnabled) playBattleTurn(match.turnSeat === match.yourSeat);
    }
  }, [turnKey, match?.yourSeat, soundEnabled]);
  useEffect(() => {
    if (!playing || !match || remaining < 1 || remaining > 3) return;
    const tickKey = `${match.matchId}:${match.deadlineAt}:${remaining}`;
    if (lastTick.current !== tickKey) {
      lastTick.current = tickKey;
      if (soundEnabled) playBattleTick();
    }
  }, [playing, match?.matchId, match?.deadlineAt, remaining, soundEnabled]);
  const award = match?.lastAward;
  const awardKey = award && match ? `${match.matchId}:${match.turnsPlayed}` : null;
  useEffect(() => {
    if (!awardKey) { setVisibleAwardKey(null); return; }
    setVisibleAwardKey(awardKey);
    const timer = window.setTimeout(() => setVisibleAwardKey(null), 2200);
    return () => window.clearTimeout(timer);
  }, [awardKey]);
  const winner = match?.winnerSeat;
  const replayEvents = useMemo(() => match ? availableReplayEvents(match) : [], [match]);
  useEffect(() => {
    if (match?.status === 'FINISHED' && replayEvents.length
        && lastReplayMatchId.current !== match.matchId) {
      lastReplayMatchId.current = match.matchId;
      setReplayOpen(true);
    }
  }, [match?.matchId, match?.status, replayEvents.length]);
  const replayOverlay = useMemo(() => match?.status === 'FINISHED' && replayOpen
      && replayEvents.length ? <BattleReplay match={match} events={replayEvents} busy={busy}
                                             onClose={() => setReplayOpen(false)}
                                             onRematch={() => { setReplayOpen(false); rematch(); }}
                                             onSearch={() => { setReplayOpen(false); void search(); }} /> : null,
      [match, replayOpen, replayEvents, busy]);
  const hintedWord = match?.board?.words.find(word => word.id === match.owlHint?.wordId);
  const canAcceptInvite = !match || match.status === 'CANCELLED'
      || match.status === 'FINISHED';

  return <div className={`app-shell print-game battle-local battle-online ${playing
      ? `battle-online--active battle-online--turn-${match.turnSeat} ${yourTurn ? 'battle-online--your-turn' : 'battle-online--opponent-turn'}`
      : match?.status === 'FINISHED' ? 'battle-online--finished' : ''} ${wordWave?.sequence === match?.version ? 'battle-online--word-wave' : ''}`}>
    <div className="paper-texture" aria-hidden="true" />
    <header className="topbar battle-topbar">
      <a className="brand" href="/" aria-label="Tek oyunculu Orbit'e dön">
        orbit<span className="brand-period">.</span>
      </a>
      <div className="battle-header-actions"><span className="battle-local-badge">Battle</span>
        <a href="/">Tek oyunculu oyuna dön ↗</a></div>
    </header>
    <main className="battle-layout">
      <div className="battle-heading">
        <span>İKİ OYUNCULU / ÇEVRİMİÇİ</span>
        <h1>Orbit Battle</h1>
        <p>Rakip bul, ortak tahtada sırayla takas yap. Doğru harf bir ek tur kazandırır.</p>
      </div>

      {playing && <div className="battle-match-status" aria-label="Maç süresi ve skor">
        <span key={turnKey} className="battle-turn-flash" aria-hidden="true" />
        <span className="battle-turn-label" role="status" aria-live="polite">
          <strong>{match.bonusTurn ? (yourTurn ? 'EK TUR SENDE' : 'RAKİBİN EK TURU')
              : (yourTurn ? 'SIRA SENDE' : 'SIRA RAKİPTE')}</strong>
          <small>{yourTurn ? 'Hamleni yap' : match.opponentUsername
              ? `@${match.opponentUsername} oynuyor` : 'Rakip oynuyor'}</small>
        </span>
        <strong className={remaining <= 3 ? 'battle-status-time battle-status-time--urgent' : 'battle-status-time'}
                aria-label={`${remaining} saniye kaldı`}>{remaining}<small> sn</small></strong>
        <span className="battle-status-score">
          <span className={`battle-status-player battle-status-player--seat-${match.yourSeat}`}>
            Sen {match.scores[match.yourSeat]}</span>
          <span aria-hidden="true"> · </span>
          <span className={`battle-status-player battle-status-player--seat-${1 - match.yourSeat}`}>
            Rakip {match.scores[1 - match.yourSeat]}</span>
        </span>
        <span className="battle-status-turns">{match.turnsPlayed} hamle</span>
        <button type="button" className="battle-sound-toggle"
                aria-label={soundEnabled ? 'Sesi kapat' : 'Sesi aç'}
                aria-pressed={soundEnabled}
                onClick={() => { unlockBattleSound(); setSoundEnabled(value => !value); }}>
          {soundEnabled ? '🔊' : '🔇'}
        </button>
      </div>}
      {playing && <div className="battle-award-slot" aria-live="polite">
        {award && visibleAwardKey === awardKey && <div className="battle-award">
          <strong>{award.timeout ? 'Süre doldu' : `+${award.points} puan`}</strong>
          <span>{award.seat === match.yourSeat ? 'Sen' : 'Rakip'} · {award.letters} yeni doğru harf
            {' · '}{award.words} tamamlanan kelime
            {award.speedBonus > 0 && ` · +${award.speedBonus} hız bonusu`}</span>
        </div>}
      </div>}
      {playing && match.opponentReconnectDeadline && <div className="battle-reconnect-notice" role="status">
        Rakibin bağlantısı koptu. {remainingBattleSeconds(match.opponentReconnectDeadline,
          match.serverNow, match.receivedAt, clock)} sn içinde dönmezse kazanırsın.
      </div>}

      {match?.board && <section className="battle-board-panel" aria-label="Ortak oyun tahtası">
        <Board level={match.board} letters={match.letters} serverStates={match.states}
               selected={selected} wave={wordWave} swapped={swapFlash}
               hintedWordId={match.owlHint?.wordId}
               showHint={hintOpen && !!match.owlHint}
               hintPicker={jokerMode === 'owl'}
               reserveHintSpace
               onHintWord={jokerMode === 'owl' && !busy ? owl : undefined}
               onCell={yourTurn && !busy
                   ? jokerMode === 'letter' ? letterJoker
                       : jokerMode === 'owl' ? undefined : id => void onCell(id)
                   : undefined} />
      </section>}

      <aside className="battle-sidebar battle-online-sidebar" aria-label="Maç durumu">
        {match?.status === 'ACTIVE' && <section className="battle-jokers" aria-label="Jokerler">
          <h2>Jokerler</h2>
          <div className="battle-joker-buttons">
            <button type="button" aria-pressed={jokerMode === 'letter'}
                    disabled={busy || !yourTurn || !match.letterJokerAvailable}
                    onClick={() => { setSelected(null); setJokerMode(jokerMode === 'letter' ? null : 'letter'); }}>
              🔤 Harf jokeri <span>{match.letterJokerAvailable ? '1' : '0'}</span>
            </button>
            <button type="button" aria-pressed={jokerMode === 'owl'}
                    disabled={busy || !match.owlAvailable}
                    onClick={() => { setSelected(null); setJokerMode(jokerMode === 'owl' ? null : 'owl'); }}>
              🦉 Baykuş <span>{match.owlAvailable ? '1' : '0'}</span>
            </button>
          </div>
          {jokerMode === 'letter' && <p>Doğru harfi yerine getirmek için tahtada yanlış bir harfe dokun. Hamle hakkın azalmaz.</p>}
          {jokerMode === 'owl' && <div className="battle-word-picker">
            <p>🦉 Satırın solundaki veya sütunun üstündeki mor oka dokun.</p>
            <button type="button" onClick={() => setJokerMode(null)}>Vazgeç</button>
          </div>}
          {match.owlHint && !hintOpen && <button type="button" className="battle-hint-reopen"
                                                 onClick={() => setHintOpen(true)}>🦉 İpucunu tekrar göster</button>}
          {match.owlHint && hintOpen && hintedWord && <div className="battle-owl-hint" role="status">
            <div className="battle-owl-hint-head">
              <strong>🦉 Baykuş</strong>
              <span>{hintedWord.cells.length} harf</span>
              <button type="button" onClick={() => setHintOpen(false)}
                      aria-label="Baykuş ipucunu kapat">×</button>
            </div>
            <div className="battle-owl-letters" aria-label="İpucu verilen kelimenin tahtadaki harfleri">
              {hintedWord.cells.map(id => <span key={id}
                                                className={`battle-owl-letter battle-owl-letter--${match.states[id].toLowerCase()}`}>
                {match.letters[id]}</span>)}
            </div>
            <p>{match.owlHint.clue}</p>
          </div>}
        </section>}
        {playing && <button type="button" className="battle-resign" disabled={busy}
                            onClick={resign}>Maçtan çekil</button>}
        {!playing && <section className="battle-social" aria-label="Oyuncu ve maç istekleri">
          {lobby?.username ? <p className="battle-username">Kullanıcı adın: <strong>@{lobby.username}</strong></p>
              : <form onSubmit={event => { event.preventDefault(); saveUsername(); }}>
                <label htmlFor="battle-username">Kullanıcı adın</label>
                <div className="battle-social-row">
                  <input id="battle-username" value={usernameInput} maxLength={21}
                         autoComplete="off" placeholder="Örn. oyuncu_1"
                         onChange={event => setUsernameInput(event.target.value)} />
                  <button type="submit" disabled={busy || !usernameInput.trim()}>Kaydet</button>
                </div>
                <small>Bir arkadaşının seni bulması için adını belirle.</small>
              </form>}
          {lobby?.username && canAcceptInvite && <form
              onSubmit={event => { event.preventDefault(); sendInvite(); }}>
            <label htmlFor="battle-opponent">Kullanıcı adıyla rakip bul</label>
            <div className="battle-social-row">
              <input id="battle-opponent" value={opponentInput} maxLength={21}
                     autoComplete="off" placeholder="Rakibin kullanıcı adı"
                     onChange={event => setOpponentInput(event.target.value)} />
              <button type="submit" disabled={busy || !opponentInput.trim()
                  || !!lobby.outgoing.length}>Maç isteği at</button>
            </div>
          </form>}
          {lobby?.outgoing.map(invite => <div className="battle-invite" key={invite.id}>
            <span>@{invite.toUsername} için {invite.rematchOf ? 'rövanş' : 'maç'} isteği bekliyor.</span>
            <button type="button" disabled={busy}
                    onClick={() => respondToInvite(invite.id, 'cancel')}>İptal et</button>
          </div>)}
          {lobby?.incoming.map(invite => <div className="battle-invite" key={invite.id}>
            <strong>@{invite.fromUsername} {invite.rematchOf ? 'rövanş' : 'maç'} istiyor.</strong>
            <div className="battle-invite-actions">
              <button type="button" disabled={busy || !canAcceptInvite}
                      onClick={() => respondToInvite(invite.id, 'accept')}>Kabul et</button>
              <button type="button" disabled={busy}
                      onClick={() => respondToInvite(invite.id, 'decline')}>Reddet</button>
            </div>
            {!canAcceptInvite && <small>Önce mevcut aramayı veya maçı bitir.</small>}
          </div>)}
        </section>}
        {!match || match.status === 'CANCELLED' ? <div className="battle-lobby">
          <h2>Rakibini bul</h2>
          <p>Başka bir cihazdan Battle açan oyuncuyla eşleşeceksin.</p>
          <button type="button" className="primary-button" disabled={busy}
                  onClick={() => void search()}>Rakip ara</button>
        </div> : match.status === 'WAITING' ? <div className="battle-lobby">
          <h2>Rakip aranıyor…</h2>
          <p>10 saniye içinde oyuncu bulunmazsa Orbit Bot ile maç başlayacak.</p>
          <button type="button" disabled={busy} onClick={() => void cancel()}>Aramayı iptal et</button>
        </div> : <>
          <div className="battle-scores">
            {match.scores.map((score, seat) => <div key={seat}
                                                    className={`battle-score battle-score--seat-${seat} ${playing && match.turnSeat === seat
                                                        ? 'battle-score--active' : ''}`}>
              <span>{seat === match.yourSeat ? 'Sen'
                  : match.opponentUsername === 'Orbit Bot' ? 'Orbit Bot'
                      : match.opponentUsername ? `@${match.opponentUsername}` : 'Rakip'}</span>
              <strong>{score}</strong>
              {playing && match.turnSeat === seat && <small>{match.bonusTurn
                  ? (seat === match.yourSeat ? 'Ek tur sende' : 'Rakip ek turda')
                  : (seat === match.yourSeat ? 'Sıra sende' : 'Sıra rakipte')}</small>}
            </div>)}
          </div>
          <div className="battle-turns"><span>Hamle</span>
            <strong>{match.turnsPlayed}</strong></div>
          {match.status === 'FINISHED' && <div className="battle-result" role="status">
            <h2>{match.forfeitedSeat != null
                ? match.finishReason === 'RESIGNED'
                    ? match.forfeitedSeat === match.yourSeat ? 'Maçtan çekildin'
                        : 'Rakip maçtan çekildi, kazandın!'
                    : match.finishReason === 'TIMEOUT_STREAK'
                        ? match.forfeitedSeat === match.yourSeat ? 'Üç tur kaçırdın, kaybettin'
                            : 'Rakip üç tur kaçırdı, kazandın!'
                        : match.forfeitedSeat === match.yourSeat ? 'Bağlantın kesildi, kaybettin'
                            : 'Rakip dönmedi, kazandın!'
                : winner === -1 ? 'Berabere!' : winner === match.yourSeat
                    ? 'Kazandın!' : 'Rakip kazandı'}</h2>
            {match.finishReason === 'TIMEOUT_STREAK' &&
                <p>Bir oyuncunun üç turunda süre dolduğu için maç bitti.</p>}
            <div className="battle-result-actions">
              <button type="button" className="primary-button" disabled={busy}
                      onClick={rematch}>Tekrar oyna</button>
              <button type="button" disabled={busy}
                      onClick={() => void search()}>Yeni rakip ara</button>
            </div>
            {!!replayEvents.length && <button type="button" className="battle-replay-open"
                                              onClick={() => setReplayOpen(true)}>Maç özetini aç</button>}
          </div>}
        </>}
        {notice && <p className="battle-notice" role="status">{notice}</p>}
        {error && <p className="battle-error" role="alert">{error}</p>}
        <p className="battle-prototype-note">Deneme sürümü. Aynı maç iki cihazda sunucu üzerinden oynanır.</p>
      </aside>
    </main>
    {replayOverlay}
    {playing && match && <div className="battle-emote-dock">
      {activeReaction && <div key={activeReaction.key}
                           className={`battle-emote-bubble ${activeReaction.kind === 'chat'
                               ? 'battle-emote-bubble--chat' : ''} ${activeReaction.seat === match.yourSeat
                               ? 'battle-emote-bubble--self' : 'battle-emote-bubble--opponent'}`}
                           role="status" aria-live="polite">
        <small>{activeReaction.seat === match.yourSeat ? 'Sen' : 'Rakip'}</small>
        <span>{activeReaction.label}</span>
      </div>}
      {emoteOpen && <div className="battle-emote-picker" role="group" aria-label="Emoji veya hazır mesaj seç">
        <div className="battle-emote-grid">{BATTLE_EMOTES.map(item => <button key={item.id} type="button"
                                           disabled={emoteCooldown}
                                           aria-label={item.id}
                                           onClick={() => sendReaction('emote', item.id)}>
          {item.label}
        </button>)}</div>
        <div className="battle-chat-presets" role="group" aria-label="Hazır mesajlar">
          {BATTLE_CHAT_PRESETS.map(item => <button key={item.id} type="button"
            disabled={emoteCooldown} onClick={() => sendReaction('chat', item.id)}>
            {item.label}
          </button>)}
        </div>
      </div>}
      <button type="button" className="battle-emote-trigger"
              aria-label="Emoji veya hazır mesaj gönder"
              aria-expanded={emoteOpen}
              disabled={emoteCooldown}
              onClick={() => setEmoteOpen(open => !open)}>
        😊
      </button>
    </div>}
  </div>;
}
