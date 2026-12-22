import { canGoBack, goBack } from '../../router';
import { Icon } from './Icon';

/**
 * Goes back to the app's page before this one. A page opened from a link has none, so then it goes to `up`, the page
 * this one belongs to, in its place: an arrow to a list, or a house to the home page.
 */
export function BackButton({ up }: { up: string }) {
  if (canGoBack()) {
    return (
      <button type="button" class="icon-button" aria-label="Back" onClick={goBack}>
        <Icon name="back" />
      </button>
    );
  }
  const home = up === '/';
  return (
    <a class="button icon-button" href={up} data-replace data-move="back" aria-label={home ? 'Home' : 'Back'}>
      <Icon name={home ? 'home' : 'back'} />
    </a>
  );
}
