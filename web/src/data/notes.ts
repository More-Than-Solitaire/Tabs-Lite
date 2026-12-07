import { deleteDoc, doc, getDoc, serverTimestamp, setDoc } from 'firebase/firestore/lite';
import { db } from '../firebase';
import { normalizeNote } from '../model/note';

const noteDoc = (uid: string, tabId: string) => doc(db, 'notes', uid, 'tabs', tabId);

/**
 * The private note the user with `uid` wrote on the tab (`notes/{uid}/tabs/{tabId}`, which only they
 * can read), or null if they haven't written one.
 */
export async function fetchMyNote(uid: string, tabId: string): Promise<string | null> {
  const snapshot = await getDoc(noteDoc(uid, tabId));
  const text = snapshot.exists() ? snapshot.data().text : null;
  return typeof text === 'string' && text !== '' ? text : null;
}

/**
 * Saves `text` as the user's note on the tab, trimmed and cut to the length the server accepts. A
 * blank note deletes it. Returns the note as saved, or null if it was deleted.
 */
export async function saveMyNote(uid: string, tabId: string, text: string): Promise<string | null> {
  const note = normalizeNote(text);
  if (note === null) {
    await deleteDoc(noteDoc(uid, tabId));
  } else {
    await setDoc(noteDoc(uid, tabId), { text: note, updatedAt: serverTimestamp() });
  }
  return note;
}
