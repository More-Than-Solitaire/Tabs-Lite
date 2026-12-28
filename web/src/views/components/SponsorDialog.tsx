import { useState } from 'preact/hooks';
import { dismissSponsorNotice, thankSponsors, useSponsorships } from '../../account/sponsorship';
import { joinNames, longDate, type SponsorNotice } from '../../model/sponsorship';
import { Modal } from './Modal';
import { PlusBenefits } from './PlusBenefits';

/** Says who sponsors the Pro the user has, while there's a notice about it to show */
export function SponsorDialog() {
  const { notice } = useSponsorships();
  return notice && <Notice key={notice.ids.join()} notice={notice} />;
}

/** The dialog, with a button that thanks the sponsors, and one that lists what Pro adds if it's for only this account */
function Notice({ notice }: { notice: SponsorNotice }) {
  const [showBenefits, setShowBenefits] = useState(false);
  return (
    <Modal title={notice.forAccount ? 'You have Tabs Lite Pro' : 'This is a Pro feature'} onClose={dismissSponsorNotice}>
      <p>
        Pro has been sponsored for {notice.forAccount ? 'you' : 'everyone'} by <strong>{joinNames(notice.names)}</strong>, until {longDate(notice.until)}.
      </p>
      {showBenefits && <PlusBenefits />}
      <div class="actions">
        {notice.forAccount && !showBenefits && (
          <button type="button" onClick={() => setShowBenefits(true)}>
            What's included
          </button>
        )}
        <button type="button" class="primary" onClick={() => void thankSponsors()}>
          Thanks!
        </button>
      </div>
    </Modal>
  );
}
