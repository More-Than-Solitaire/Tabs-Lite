import { dismissSponsorNotice, thankSponsors, useSponsorships } from '../../account/sponsorship';
import { joinNames, longDate } from '../../model/sponsorship';
import { Modal } from './Modal';

/** Says who sponsors the Pro the user has, the first time they use a Pro feature; the button thanks them */
export function SponsorDialog() {
  const { notice } = useSponsorships();
  if (!notice) return null;
  return (
    <Modal title="This is a Pro feature" onClose={dismissSponsorNotice}>
      <p>
        Pro has been sponsored for {notice.forAccount ? 'you' : 'everyone'} by <strong>{joinNames(notice.names)}</strong>, until {longDate(notice.until)}.
      </p>
      <div class="actions">
        <button type="button" class="primary" onClick={() => void thankSponsors()}>
          Thanks!
        </button>
      </div>
    </Modal>
  );
}
