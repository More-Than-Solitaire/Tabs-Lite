import { navigate } from '../../router';
import { askToConfirm } from './ConfirmDialog';
import { proPromptShown } from '../../account/proMetrics';
import type { ProFeature } from '../../model/proMetrics';

/** Says that `feature` needs Pro (`need`, a sentence), and goes to the account page, where it's sold, if they want it. */
export async function offerPro(need: string, feature: ProFeature): Promise<void> {
  proPromptShown(feature);
  if (await askToConfirm({ title: 'Tabs Lite Pro', text: need, action: 'Get Pro' })) navigate('/account');
}
