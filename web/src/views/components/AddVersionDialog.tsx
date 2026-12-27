import type { Tab } from '../../data/tabs';
import { shortRating } from '../../model/rating';
import { createTabUrl } from '../routes';
import { capitalize } from '../text';
import { Modal } from './Modal';

/** Asks whether a new version of the song starts from its most `popular` one's content, or from nothing. */
export function AddVersionDialog({ songId, popular, onClose }: { songId: string; popular: Tab; onClose: () => void }) {
  const name = [`Version ${popular.version || 1}`, popular.part && capitalize(popular.part), shortRating(popular.rating, popular.votes)].filter(Boolean).join(' · ');
  return (
    <Modal title="Add a version" class="edit-tab-dialog" onClose={onClose}>
      <p>Start with the most popular version and change what you play differently, or write yours from scratch.</p>
      <a class="button primary" href={createTabUrl(songId, popular.id)}>
        Start from the most popular
      </a>
      <p class="add-version-source">{name}</p>
      <a class="button" href={createTabUrl(songId)}>
        Start empty
      </a>
    </Modal>
  );
}
