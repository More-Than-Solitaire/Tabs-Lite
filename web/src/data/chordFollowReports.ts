/** Sends how chord following (Smart Scroll) went, to improve it. Signed in only, as the backend's rules require; nobody can read them back. */
import { addDoc, collection, serverTimestamp } from 'firebase/firestore/lite';
import { db } from '../firebase';
import type { ChordFollowCalibrationReport, ChordFollowSessionReport } from '../model/chordFollowReport';
import { reportError } from '../sentry';

/** Sends how a stretch of chord following went. A failure only means it's not sent. */
export const sendSessionReport = (report: ChordFollowSessionReport): Promise<void> => send('chordFollowSessions', report, 'tab.chord_follow.session_upload');

/** Sends what a calibration found. A failure only means it's not sent. */
export const sendCalibrationReport = (report: ChordFollowCalibrationReport): Promise<void> =>
  send('chordFollowCalibrations', report, 'tab.chord_follow.calibration_upload');

/** Adds `report` to `path` as the app does, with the tab's fields at the top; `what` names it if it fails */
async function send(path: string, { tab, ...report }: ChordFollowSessionReport | ChordFollowCalibrationReport, what: string): Promise<void> {
  try {
    // the rules count the fields, so one more or less than the app sends is refused
    await addDoc(collection(db, path), { ...report, ...tab, createdAt: serverTimestamp() });
  } catch (e) {
    reportError(e, what);
  }
}
