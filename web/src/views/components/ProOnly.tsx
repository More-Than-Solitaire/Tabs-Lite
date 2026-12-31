import type { ComponentChildren } from 'preact';
import { useEffect } from 'preact/hooks';
import { useAccount } from '../../account/account';
import { onProFeatureUsed } from '../../account/sponsorship';
import { ProNeededPage } from '../ProNeededPage';

/**
 * Search, browse, artist and song pages are only for signed-in Pro accounts: everyone else is told
 * so, and can sign in there and come back. `placeholder` stands for the page until it's known
 * whether the account has Pro.
 */
export function ProOnly({ placeholder, children }: { placeholder: ComponentChildren; children: ComponentChildren }) {
  const { isPlus, plusKnown } = useAccount();
  const allowed = plusKnown && isPlus;
  useEffect(() => {
    if (allowed) void onProFeatureUsed('search');
  }, [allowed]);
  if (!plusKnown) return <>{placeholder}</>;
  return isPlus ? <>{children}</> : <ProNeededPage />;
}
