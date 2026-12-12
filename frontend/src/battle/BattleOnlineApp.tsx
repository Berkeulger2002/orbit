import { useCallback, useEffect, useRef, useState } from 'react';
import Board from '../game/components/Board.tsx';
import { withSession } from '../game/gameFlow.ts';
import type { Session } from '../api.ts';
import { acceptBattleInvite, battleLobby, battleMove, battleSocketUrl,
  cancelBattleInvite, cancelBattleSearch, currentBattle, declineBattleInvite,
  inviteBattlePlayer, requestBattleRematch, searchBattle, setBattleUsername,
  useBattleLetterJoker, useBattleOwl,
  type BattleLobby, type BattleView } from './battleApi.ts';
import { remainingBattleSeconds } from './battleClock.ts';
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
  const [selected, setSelected] = useState<number | null>(null);
  const [jokerMode, setJokerMode] = useState<'owl' | 'letter' | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const [clock, setClock] = useState(Date.now());
  const [soundEnabled, setSoundEnabled] = useState(true);
  const lastTurn = useRef<string | null>(null);
  const lastTick = useRef<string | null>(null);

  const accept = useCallback((view: BattleView | null) => {
    const received = view && { ...view, receivedAt: Date.now() };
    setMatch(previous => {
      if (!view) return previous;
      if (!previous) return received;
      if (view.matchId === previous.matchId) {
        return view.version >= previous.version ? received : previous;
      }
      return Date.parse(view.createdAt) > Date.parse(previous.createdAt)
        ? received : previous;
    });
  }, []);

  const refresh = useCallback(async () => {
    try {
      const result = await withSession(async ready => Promise.all([
        currentBattle(ready), battleLobby(ready),
      ]));
      setSession(result.session);
      accept(result.value[0]);
      setLobby(result.value[1]);
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : 'Maç durumu alınamadı.');
    }
  }, [accept]);

  useEffect(() => { void refresh(); }, [refresh]);
  useEffect(() => { setSelected(null); }, [match?.matchId, match?.version]);
  useEffect(() => { setJokerMode(null); }, [match?.matchId]);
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
    let socket: WebSocket | null = null;
    let reconnectTimer: number | undefined;
    let retries = 0;
    const connect = () => {
      if (stopped) return;
      socket = new WebSocket(battleSocketUrl());
      socket.onopen = () => {
        retries = 0;
        socket?.send(JSON.stringify({ type: 'AUTH', token: session.token }));
      };
      socket.onmessage = () => { void refresh(); };
      socket.onclose = () => {
        if (!stopped) {
          retries = Math.min(retries + 1, 5);
          reconnectTimer = window.setTimeout(connect, 500 * 2 ** retries);
        }
      };
    };
    connect();
    // A missed WebSocket event or a server restart is recovered by this read.
    const poll = window.setInterval(() => { void refresh(); }, 3000);
    return () => {
      stopped = true;
      window.clearInterval(poll);
      window.clearTimeout(reconnectTimer);
      socket?.close();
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
      setNotice('Baykuş ipucunu gösterdi.');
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
  const winner = match?.winnerSeat;
  const canAcceptInvite = !match || match.status === 'CANCELLED'
    || match.status === 'FINISHED';

  return <div className={`app-shell print-game battle-local battle-online ${playing
    ? 'battle-online--active' : match?.status === 'FINISHED' ? 'battle-online--finished' : ''}`}>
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
        <p>Rakip bul, ortak tahtada sırayla birer takas yap.</p>
      </div>

      {playing && <div className="battle-match-status" aria-label="Maç süresi ve skor">
        <span className={yourTurn ? 'battle-turn-label battle-turn-label--yours' : 'battle-turn-label'}>
          {yourTurn ? 'Sıra sende' : 'Sıra rakipte'}
        </span>
        <strong className={remaining <= 3 ? 'battle-status-time battle-status-time--urgent' : 'battle-status-time'}
          aria-label={`${remaining} saniye kaldı`}>{remaining}<small> sn</small></strong>
        <span className="battle-status-score">{match.scores[match.yourSeat]} : {match.scores[1 - match.yourSeat]}</span>
        <span className="battle-status-turns">{match.turnsPlayed}/{match.maxTurns} hamle</span>
        <button type="button" className="battle-sound-toggle"
          aria-label={soundEnabled ? 'Sesi kapat' : 'Sesi aç'}
          aria-pressed={soundEnabled}
          onClick={() => { unlockBattleSound(); setSoundEnabled(value => !value); }}>
          {soundEnabled ? '🔊' : '🔇'}
        </button>
      </div>}
      {playing && match.opponentReconnectDeadline && <div className="battle-reconnect-notice" role="status">
        Rakibin bağlantısı koptu. {remainingBattleSeconds(match.opponentReconnectDeadline,
          match.serverNow, match.receivedAt, clock)} sn içinde dönmezse kazanırsın.
      </div>}

      {match?.board && <section className="battle-board-panel" aria-label="Ortak oyun tahtası">
        <Board level={match.board} letters={match.letters} serverStates={match.states}
          selected={selected} onCell={yourTurn && !busy
            ? jokerMode === 'letter' ? letterJoker : id => void onCell(id)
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
          {jokerMode === 'owl' && match.board && <div className="battle-word-picker">
            <p>İpucu istediğin kelimeyi seç:</p>
            <div>{match.board.words.map(word => {
              const first = match.board!.cells[word.cells[0]];
              const position = word.dir === 'H' ? `${first.y + 1}. satır`
                : `${first.x + 1}. sütun`;
              return <button type="button" key={word.id} disabled={busy}
                onClick={() => owl(word.id)}>{position} · {word.dir === 'H' ? 'yatay' : 'dikey'}
                {' · '}{word.cells.length} harf</button>;
            })}</div>
          </div>}
          {match.owlHint && <div className="battle-owl-hint" role="status">
            <strong>🦉 İpucu · {match.owlHint.wordId + 1}. kelime</strong>
            <p>{match.owlHint.clue}</p>
          </div>}
        </section>}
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
          <p>İkinci oyuncu bağlanınca maç otomatik başlayacak.</p>
          <button type="button" disabled={busy} onClick={() => void cancel()}>Aramayı iptal et</button>
        </div> : <>
          <div className="battle-scores">
            {match.scores.map((score, seat) => <div key={seat}
              className={`battle-score ${playing && match.turnSeat === seat
                ? 'battle-score--active' : ''}`}>
              <span>{seat === match.yourSeat ? 'Sen'
                : match.opponentUsername ? `@${match.opponentUsername}` : 'Rakip'}</span>
              <strong>{score}</strong>
              {playing && match.turnSeat === seat && <small>{yourTurn && seat === match.yourSeat
                ? 'Sıra sende' : 'Sıra rakipte'}</small>}
            </div>)}
          </div>
          {award && <div className="battle-award" key={match.version} aria-live="polite">
            <strong>{award.timeout ? 'Süre doldu' : `+${award.points} puan`}</strong>
            <span>{award.seat === match.yourSeat ? 'Sen' : 'Rakip'} · {award.letters} yeni doğru harf
              {' · '}{award.words} tamamlanan kelime</span>
          </div>}
          <div className="battle-turns"><span>Hamle</span>
            <strong>{match.turnsPlayed} / {match.maxTurns}</strong></div>
          {match.status === 'FINISHED' && <div className="battle-result" role="status">
            <h2>{match.forfeitedSeat != null
              ? match.forfeitedSeat === match.yourSeat ? 'Bağlantın kesildi, kaybettin'
                : 'Rakip dönmedi, kazandın!'
              : winner === -1 ? 'Berabere!' : winner === match.yourSeat
                ? 'Kazandın!' : 'Rakip kazandı'}</h2>
            <div className="battle-result-actions">
              <button type="button" className="primary-button" disabled={busy}
                onClick={rematch}>Tekrar oyna</button>
              <button type="button" disabled={busy}
                onClick={() => void search()}>Yeni rakip ara</button>
            </div>
          </div>}
        </>}
        {notice && <p className="battle-notice" role="status">{notice}</p>}
        {error && <p className="battle-error" role="alert">{error}</p>}
        <p className="battle-prototype-note">Deneme sürümü. Aynı maç iki cihazda sunucu üzerinden oynanır.</p>
      </aside>
    </main>
  </div>;
}
