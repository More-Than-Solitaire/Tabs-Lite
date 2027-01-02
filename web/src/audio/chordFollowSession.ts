import type { ChordFollowState, SeekPrecision } from '../model/chordFollower';
import type { ChordFollowCalibrationReport, ChordFollowSessionReport, ChordFollowTab } from '../model/chordFollowReport';
import type { ChordSequence } from '../model/chordSequence';
import type { ChordFollowCalibration } from '../model/chordTemplate';
import { DEFAULT_CALIBRATION } from '../model/chordTemplate';
import type { CalibrationProgress } from '../model/chordListening';
import type { calibrateChords, ChordCalibration, ChordFollowing, followChords, ListeningFailure } from './chordAudio';

/** Putting the position right in the first ms of following isn't a correction: the screen sets it as following starts */
const CORRECTIONS_IGNORED_MS = 5_000;
/** Corrections are counted over this many ms */
const CORRECTIONS_WINDOW_MS = 60_000;
/** This many corrections in `CORRECTIONS_WINDOW_MS` mean following isn't working well */
const CORRECTIONS_TO_OFFER_CALIBRATION = 3;

/** How a calibration is going */
export interface CalibrationState extends CalibrationProgress {
  /** Whether it's being worked out from what was heard, when it can't be cancelled */
  fitting: boolean;
}

/** What the screen shows about following and calibrating */
export interface FollowSessionState {
  /** The index of the chord the player is at, or null while neither following nor calibrating */
  eventIndex: number | null;
  /** How following goes, or null while it isn't */
  status: ChordFollowState['status'] | null;
  /** The calibration under way, or null */
  calibration: CalibrationState | null;
}

/** How a calibration ended: it's in use, it was no better than the one before, or too little was heard */
export type CalibrationOutcome = 'improved' | 'notBetter' | 'tooShort';

/** What the session needs from the page */
export interface FollowSessionHost {
  /** Listens to the microphone (`chordAudio.ts`) */
  audio: { followChords: typeof followChords; calibrateChords: typeof calibrateChords };
  /** The calibration in use, or null for the defaults */
  calibration: () => ChordFollowCalibration | null;
  saveCalibration: (calibration: ChordFollowCalibration) => void;
  onState: (state: FollowSessionState) => void;
  /** Following isn't working well; called at most once */
  onStruggling: () => void;
  onCalibrated: (outcome: CalibrationOutcome) => void;
  /** Listening stopped by itself, and with it a calibration under way */
  onFailure: (failure: ListeningFailure) => void;
  /** The tab whose chords are followed, as shown, for the reports */
  tab: () => ChordFollowTab | null;
  /** The instrument picked in the settings, for the reports */
  instrument: () => string;
  /** Whether someone is signed in, which the backend requires for the reports: signed out there are none */
  isSignedIn: () => boolean;
  /** Sends how a stretch of following went */
  sendSession: (report: ChordFollowSessionReport) => void;
  /** Sends what a calibration found */
  sendCalibration: (report: ChordFollowCalibrationReport) => void;
  /** Something failed that shouldn't */
  onError: (error: unknown) => void;
  /** Milliseconds from any fixed moment */
  now: () => number;
}

/**
 * Following a tab's chords (Smart Scroll) and calibrating that, for the tab page. Port of the app's `ChordFollowSession.kt`, without
 * its frame-by-frame recordings and usage metrics.
 */
export class ChordFollowSession {
  /** The chords shown, or null before the first `start` */
  private sequence: ChordSequence | null = null;
  /** The tab's capo fret, 0 for none */
  private capo = 0;
  /** Whether the page wants the chords followed */
  private wanted = false;
  private following: ChordFollowing | null = null;
  private calibrating: ChordCalibration | null = null;
  /** The index of the chord the player was last at */
  private index = 0;
  /** The last chord on the screen, or null if unknown */
  private lastVisible: number | null = null;
  private status: FollowSessionState['status'] = null;
  private calibration: CalibrationState | null = null;
  /** When following started */
  private startedAt = 0;
  /** When the user put the position right by hand */
  private corrections: number[] = [];
  /** Whether calibrating was offered, which it is only once */
  private offered = false;
  /** Whether it was offered since following started, for the report */
  private offeredNow = false;
  /** The key the last calibration found, and the chords it was found for: it's only right for those */
  private knownKey: { sequence: ChordSequence; keyOffset: number } | null = null;

  constructor(private readonly host: FollowSessionHost) {}

  /** Whether the user is calibrating */
  get isCalibrating(): boolean {
    return this.calibration !== null;
  }

  /** Follows `sequence`, from the chord at `index` or else the last one; also called when the chords change. */
  start(sequence: ChordSequence, capo: number, index: number | null = null): void {
    const changed = sequence !== this.sequence;
    this.wanted = true;
    this.sequence = sequence;
    this.capo = capo;
    if (index !== null) this.index = index;
    // it goes on by itself once the calibration is worked out
    if (this.calibration?.fitting) return;
    if (this.calibrating && !changed) return;
    // what was heard doesn't match the new chords
    this.dropCalibration();
    this.follow();
  }

  /** Turns the microphone off, giving up a calibration unless it's being worked out */
  stop(): void {
    this.wanted = false;
    this.stopFollowing();
    if (!this.calibration?.fitting) this.dropCalibration();
    this.changed();
  }

  /** Stops everything for good, as the page is closed */
  close(): void {
    this.wanted = false;
    this.stopFollowing();
    this.dropCalibration();
  }

  /** Turns the microphone off while the page is hidden, keeping what a calibration has heard. Returns false if none is listening. */
  pauseCalibration(): boolean {
    if (!this.calibrating || this.calibration?.fitting) return false;
    this.calibrating.pause();
    return true;
  }

  /** Listens again after `pauseCalibration` */
  resumeCalibration(): void {
    if (!this.calibration?.fitting) this.calibrating?.resume();
  }

  /** The last chord on the screen is now `eventIndex` (null if unknown), which following doesn't move past */
  setLastVisible(eventIndex: number | null): void {
    if (eventIndex === this.lastVisible) return;
    this.lastVisible = eventIndex;
    this.following?.setLastVisible(eventIndex);
  }

  /** The player is at the chord at `eventIndex`, as sure as `precision` */
  setPosition(eventIndex: number, precision: SeekPrecision): void {
    if (this.calibration?.fitting) return;
    this.index = eventIndex;
    if (this.calibrating) {
      this.calibrating.setPosition(eventIndex);
      return;
    }
    if (!this.following) return;
    this.following.seek(eventIndex, precision);
    this.noteCorrection();
    // at once rather than with the next sound, so the page doesn't scroll back to where it was
    this.changed();
  }

  /** Starts calibrating, from the chord the player is on */
  startCalibration(): void {
    const { sequence } = this;
    if (!sequence || !this.wanted || this.calibration) return;
    this.stopFollowing(true);
    this.offered = true;
    const eventIndex = this.startIndex(sequence);
    this.calibration = { eventIndex, chordChanges: 0, canFinish: false, fitting: false };
    this.calibrating = this.host.audio.calibrateChords(
      sequence,
      eventIndex,
      this.host.tab(),
      (progress) => {
        if (!this.calibration || this.calibration.fitting) return;
        this.index = progress.eventIndex;
        this.calibration = { ...progress, fitting: false };
        this.changed();
      },
      (failure) => this.fail(failure),
    );
    this.changed();
  }

  /** The player moved on to the next chord while calibrating */
  nextChord(): void {
    if (!this.calibration?.fitting) this.calibrating?.next();
  }

  /** Stops calibrating without changing anything, and follows the chords again */
  cancelCalibration(): void {
    if (!this.calibration || this.calibration.fitting) return;
    this.dropCalibration();
    this.followAgain();
  }

  /** Works out a calibration from what was played, uses it if it's better than the one in use, and follows the chords again */
  async finishCalibration(): Promise<void> {
    const { calibrating, calibration, sequence } = this;
    if (!calibrating || !sequence || !calibration?.canFinish || calibration.fitting) return;
    this.calibration = { ...calibration, fitting: true };
    this.changed();
    let outcome: CalibrationOutcome = 'tooShort';
    try {
      const result = await calibrating.finish(this.capo, this.host.calibration() ?? DEFAULT_CALIBRATION, this.host.instrument());
      if (result && this.host.isSignedIn()) this.host.sendCalibration(result.report);
      if (this.calibrating !== calibrating) return;
      if (result) outcome = result.improved ? 'improved' : 'notBetter';
      if (result?.improved) {
        this.host.saveCalibration(result.calibration);
        this.knownKey = { sequence, keyOffset: result.keyOffset };
      }
    } catch (e) {
      if (this.calibrating !== calibrating) return;
      this.host.onError(e);
    }
    this.calibrating = null;
    this.calibration = null;
    this.host.onCalibrated(outcome);
    this.followAgain();
  }

  /** Follows the chords again after calibrating, if the page still wants that */
  private followAgain(): void {
    if (this.wanted) this.follow();
    else this.changed();
  }

  /** Listens to follow the chords, from the one the player was last at */
  private follow(): void {
    const { sequence, knownKey } = this;
    this.stopFollowing();
    if (!sequence || sequence.events.length === 0) return;
    this.index = this.startIndex(sequence);
    this.startedAt = this.host.now();
    this.corrections = [];
    this.offeredNow = false;
    this.status = 'Listening';
    this.following = this.host.audio.followChords(
      {
        sequence,
        capo: this.capo,
        startIndex: this.index,
        calibration: this.host.calibration() ?? undefined,
        knownKeyOffset: knownKey?.sequence === sequence ? knownKey.keyOffset : undefined,
        lastVisible: this.lastVisible,
        tab: this.host.tab(),
      },
      (state) => {
        this.index = state.eventIndex;
        this.status = state.status;
        this.changed();
        if (state.struggling) this.offerCalibration();
      },
      (failure) => this.fail(failure),
    );
    this.changed();
  }

  /** Turns the microphone off if it's on to follow, and sends how that went; `toCalibrate` if it's because the player calibrates */
  private stopFollowing(toCalibrate = false): void {
    const { following, host } = this;
    const details = host.isSignedIn() ? { instrument: host.instrument(), calibrationOffered: this.offeredNow, calibrationStarted: toCalibrate } : null;
    this.following = null;
    void following?.stop(details).then((report) => report && host.sendSession(report));
    this.status = null;
  }

  /** Forgets the calibration under way, if there's one */
  private dropCalibration(): void {
    this.calibrating?.cancel();
    this.calibrating = null;
    this.calibration = null;
  }

  /** Listening stopped by itself */
  private fail(failure: ListeningFailure): void {
    this.stopFollowing();
    this.dropCalibration();
    this.changed();
    this.host.onFailure(failure);
  }

  /** The chord the player was last at, which another version of the song may not have */
  private startIndex({ events }: ChordSequence): number {
    return Math.min(Math.max(0, this.index), events.length - 1);
  }

  /** Counts the user putting the position right by hand, offering to calibrate after several in a short time */
  private noteCorrection(): void {
    const now = this.host.now();
    if (now - this.startedAt < CORRECTIONS_IGNORED_MS) return;
    this.corrections = [...this.corrections.filter((at) => now - at <= CORRECTIONS_WINDOW_MS), now];
    if (this.corrections.length >= CORRECTIONS_TO_OFFER_CALIBRATION) this.offerCalibration();
  }

  private offerCalibration(): void {
    if (this.offered || this.calibration) return;
    this.offered = true;
    this.offeredNow = true;
    this.host.onStruggling();
  }

  /** Tells the page how it goes now */
  private changed(): void {
    const { status, calibration } = this;
    this.host.onState({ eventIndex: calibration?.eventIndex ?? (status === null ? null : this.index), status, calibration });
  }
}
