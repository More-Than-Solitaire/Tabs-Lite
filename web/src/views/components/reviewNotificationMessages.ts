import type { OptInOutcome } from '../../data/reviewNotifications';
import { showSnackbar } from './Snackbar';

/** Says how turning on review notifications went. */
export function sayHowOptInWent(outcome: OptInOutcome): void {
  if (outcome === 'granted') showSnackbar('Review notifications are on.');
  else if (outcome === 'denied') showSnackbar('Your browser didn’t allow notifications.');
  else showSnackbar('Couldn’t turn on notifications. You can try again in Settings.');
}
