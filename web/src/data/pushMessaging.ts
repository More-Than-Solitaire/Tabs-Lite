import { deleteInstallations, getInstallations } from 'firebase/installations';
import { getMessaging, isSupported, onRegistered, register, unregister } from 'firebase/messaging';
import { app } from '../firebase';

/** Firebase Cloud Messaging, in a chunk of its own: `reviewNotifications.ts` loads it once someone turns notifications on. */

/**
 * Registers this browser for push messages, received by the service worker `serviceWorkerRegistration`, and returns its Firebase
 * installation ID. Throws if the browser or Firebase refuses.
 */
export async function registerForPush(serviceWorkerRegistration: ServiceWorkerRegistration, vapidKey: string): Promise<string> {
  // getMessaging() only says so in a rejection nothing can catch
  if (!(await isSupported())) throw new Error('This browser has no push messages');
  const messaging = getMessaging(app);
  let fid = '';
  const stopListening = onRegistered(messaging, (id) => void (fid = id));
  try {
    await register(messaging, { vapidKey, serviceWorkerRegistration });
  } finally {
    stopListening();
  }
  return fid;
}

/** Has Firebase forget this browser, so the next [registerForPush] starts over. Throws if it couldn't be reached. */
export async function unregisterFromPush(): Promise<void> {
  try {
    await unregister(getMessaging(app));
  } catch {
    // the SDK keeps its record when this fails, even if the registration is long gone, and then skips registering for a week
    await deleteInstallations(getInstallations(app));
  }
}
