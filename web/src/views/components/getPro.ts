import { navigate } from '../../router';
import { askToConfirm } from './ConfirmDialog';

/** Says that a feature needs Pro (`need`, a sentence), and goes to the account page, where it's sold, if they want it. */
export async function offerPro(need: string): Promise<void> {
  if (await askToConfirm({ title: 'Tabs Lite Pro', text: need, action: 'Get Pro' })) navigate('/account');
}
