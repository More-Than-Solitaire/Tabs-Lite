import { useEffect, useRef } from 'preact/hooks';
import { playTimer } from '../../model/playHistory';
import type { Tab } from '../../model/tab';
import { onTabOpened, onTabPlayed } from '../../store/playHistory';

/** Puts the tab on the page in the play history: as opened now, and as played once it has been on screen for long enough or `playing` */
export function usePlayRecorder(tab: Tab, playing: boolean): void {
  const timer = useRef<ReturnType<typeof playTimer> | null>(null);
  useEffect(() => {
    onTabOpened(tab);
    const started = playTimer(() => onTabPlayed(tab.id));
    timer.current = started;
    const update = () => started.shown(document.visibilityState === 'visible');
    update();
    document.addEventListener('visibilitychange', update);
    return () => {
      document.removeEventListener('visibilitychange', update);
      started.stop();
    };
  }, [tab.id]);
  useEffect(() => {
    if (playing) timer.current?.playing();
  }, [playing]);
}
