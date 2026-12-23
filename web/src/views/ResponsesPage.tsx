import { useAccount } from '../account/account';
import { useReviewResponses } from '../data/reviewResponses';
import { outcomeMessage, outcomeTitle } from '../model/reviewResponse';
import { NewResponseIcon } from './components/ReviewResponses';
import { SignInLink } from './components/SignInLink';
import { useTitle } from './components/useTitle';
import { tabUrl } from './routes';

/** What moderators answered about each of the user's tabs and suggested fixes, each linking to its tab (`/responses`). */
export function ResponsesPage() {
  const { ready, user } = useAccount();
  const responses = useReviewResponses();
  useTitle('Responses from moderators');
  return (
    <section>
      <h1>Responses from moderators</h1>
      {responses.length > 0 ? (
        <ul class="song-list response-list">
          {responses.map((response) => (
            <li key={response.tabId}>
              <a href={tabUrl(response.tabId)}>
                <span class="response-outcome">{outcomeTitle(response)}</span>
                <span class="song-name">
                  {response.songName} · {response.artistName}
                </span>
                <span class="response-reason">{outcomeMessage(response)}</span>
              </a>
              <NewResponseIcon tabId={response.tabId} />
            </li>
          ))}
        </ul>
      ) : (
        ready && (
          <p class="status">
            {user ? (
              'No responses right now.'
            ) : (
              <>
                <SignInLink>Sign in</SignInLink> to see what moderators said about your tabs and fixes.
              </>
            )}
          </p>
        )
      )}
    </section>
  );
}
