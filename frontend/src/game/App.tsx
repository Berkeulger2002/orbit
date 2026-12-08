import HowToPlay from './HowToPlay.tsx';
import Archive from './Archive.tsx';
import { useGameController } from './hooks/useGameController.ts';
import GameScreen from './screens/GameScreen.tsx';
import Topbar from './components/Topbar.tsx';
import RewardModal from './components/RewardModal.tsx';
import StatsScreen from './screens/StatsScreen.tsx';

export default function App() {
  const game = useGameController();
  const {
    level, progress, selected,
    showHelp, setShowHelp, showStats, setShowStats, showArchive,
    archiveSession, archiveError,
    closeArchive, summary, retryStats,
    acceptExtraMoves, declineExtraMoves, adBusy, openStats,
    openArchive, chooseArchive, returnToday, closeHelp,
    setSelected,
  } = game;
  return (
      <div
          className="app-shell print-game"
          onClick={event => {
            if (
                event.target === event.currentTarget &&
                selected !== null
            ) {
              setSelected(null);
            }
          }}
      >
        <div
            className="paper-texture"
            aria-hidden="true"
        />

        <Topbar onOpenArchive={openArchive} onOpenHelp={() => setShowHelp(true)} onOpenStats={openStats} />

        <GameScreen game={game} />

        {level && progress?.offerPending && (
            <RewardModal onAccept={acceptExtraMoves} onDecline={declineExtraMoves}
              busy={adBusy} />
        )}

        {showHelp && (
            <HowToPlay onClose={closeHelp} />
        )}

        {showArchive && (
            <Archive
                session={archiveSession}
                sessionError={archiveError}
                onClose={closeArchive}
                onChoose={chooseArchive}
                onToday={returnToday}
            />
        )}

        {showStats && (
            <StatsScreen summary={summary} retryStats={retryStats} onClose={() => setShowStats(false)} />
        )}
      </div>
  );
}
