import { isIos } from '../links';

/** What Pro adds, to go in a card or dialog about it */
export function PlusBenefits() {
  return (
    <ul class="benefits">
      {/* elsewhere, search is in the app */}
      {isIos() && <li>Search over a million tabs, and browse songs and artists</li>}
      <li>Sync favorites, playlists, tags and saved searches</li>
      <li>Share playlists and private tabs</li>
      <li>Bluetooth page turner and foot pedal support</li>
      <li>More instruments and alternate tunings</li>
      <li>Custom tab simplification</li>
      <li>Priority support</li>
    </ul>
  );
}
