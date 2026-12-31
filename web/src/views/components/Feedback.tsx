import { useEffect, useRef, useState } from 'preact/hooks';
import { useAccount } from '../../account/account';
import { feedbackEmailUrl, screenshotProblem } from '../../model/feedback';
import { isReporting, sendFeedback } from '../../sentry';
import { SUPPORT_EMAIL } from '../links';
import { Icon } from './Icon';
import { Modal } from './Modal';
import { ProBadge } from './ProBadge';
import { showSnackbar } from './Snackbar';
import { proFeatureInUse } from '../../account/proMetrics';

/** What the feedback is about, which the form's title says and its tags tell us */
interface FeedbackSubject {
  /** The tab it's about */
  tabId?: string;
  /** More context to send, without anything that says who the user is; undefined values are left out */
  tags?: Record<string, string | undefined>;
  /** The form's title, if not about sending feedback */
  title?: string;
}

/** What the user has filled in. `email` is null until they change it, when it's the account's. */
interface Draft {
  message: string;
  email: string | null;
  screenshot: File | null;
}

/** A form to show: what it's about and what it starts with */
interface FeedbackRequest {
  subject: FeedbackSubject;
  draft: Draft;
}

const EMPTY: Draft = { message: '', email: null, screenshot: null };
/** Shown when feedback didn't get through */
const FAILED = "Sorry, your feedback couldn't be sent.";

let listener: ((request: FeedbackRequest | null) => void) | null = null;

/** Opens the Send feedback form, or an email where the site has nowhere to send the form (a build without Sentry). */
export function openFeedback(subject: FeedbackSubject = {}) {
  if (isReporting) listener?.({ subject, draft: EMPTY });
  else location.href = feedbackEmailUrl(SUPPORT_EMAIL, subject.tabId);
}

/** Where `openFeedback`'s form shows. The app has one, over whichever page is open. */
export function Feedback() {
  const [request, setRequest] = useState<FeedbackRequest | null>(null);
  useEffect(() => {
    listener = setRequest;
    return () => void (listener = null);
  }, []);
  return request && <FeedbackForm request={request} onClose={() => setRequest(null)} />;
}

/** The form. Closing it with something written offers to bring it back. */
function FeedbackForm({ request: { subject, draft: initial }, onClose }: { request: FeedbackRequest; onClose: () => void }) {
  const { user, isPlus } = useAccount();
  const [draft, setDraft] = useState(initial);
  const [sending, setSending] = useState(false);
  const [problem, setProblem] = useState<'empty' | 'failed' | null>(null);
  const [imageProblem, setImageProblem] = useState<string | null>(null);
  const fileInput = useRef<HTMLInputElement>(null);
  const messageField = useRef<HTMLTextAreaElement>(null);
  /** Whether the form was closed, so what became of feedback being sent is said in a snackbar */
  const closed = useRef(false);
  const preview = useObjectUrl(draft.screenshot);
  const email = draft.email ?? user?.email ?? '';
  const change = (changes: Partial<Draft>) => setDraft((d) => ({ ...d, ...changes }));
  const reopen = () => listener?.({ subject, draft });

  const close = () => {
    closed.current = true;
    onClose();
    if (!sending && draft.message.trim()) showSnackbar('Feedback discarded', { label: 'Undo', run: reopen });
  };

  const attach = (file: File | undefined) => {
    if (!file) return;
    const refused = screenshotProblem(file);
    setImageProblem(refused);
    if (!refused) change({ screenshot: file });
  };

  const send = async () => {
    if (sending) return;
    const message = draft.message.trim();
    if (!message) {
      setProblem('empty');
      messageField.current?.focus();
      return;
    }
    setProblem(null);
    setSending(true);
    proFeatureInUse('priority_support');
    const result = await sendFeedback({
      message,
      email: email.trim() || undefined,
      screenshot: draft.screenshot,
      tags: { tab_id: subject.tabId, ...subject.tags },
    });
    setSending(false);
    if (result === 'failed') {
      if (closed.current) showSnackbar(FAILED, { label: 'Try again', run: reopen });
      else setProblem('failed');
      return;
    }
    if (!closed.current) onClose();
    showSnackbar(result === 'sent' ? 'Thanks, your feedback was sent' : "Thanks. Your feedback will be sent once you're back online");
  };

  return (
    <Modal title={subject.title ?? (subject.tabId ? 'Send feedback about this tab' : 'Send feedback')} class="feedback" onClose={close}>
      <form
        class="stack"
        onSubmit={(e) => {
          e.preventDefault();
          void send();
        }}
        onPaste={(e) => {
          const image = [...(e.clipboardData?.files ?? [])].find((f) => f.type.startsWith('image/'));
          if (!image || sending) return;
          e.preventDefault();
          attach(image);
        }}
      >
        <p class="hint">Tell us what went wrong or what you'd like to see.</p>
        <label>
          What happened?
          <textarea
            ref={messageField}
            rows={5}
            value={draft.message}
            disabled={sending}
            autoFocus
            aria-invalid={problem === 'empty'}
            onInput={(e) => {
              change({ message: e.currentTarget.value });
              setProblem(null);
            }}
          />
        </label>
        {problem === 'empty' && (
          <p class="status error" role="alert">
            Write your feedback first
          </p>
        )}
        <label>
          Email (optional)
          <input type="email" value={email} disabled={sending} autocomplete="email" onInput={(e) => change({ email: e.currentTarget.value })} />
          <small class="hint">Only if you'd like a reply</small>
        </label>
        <div class="feedback-screenshot">
          {preview && <img src={preview} alt="Screenshot that will be sent" />}
          <button type="button" disabled={sending} onClick={() => (draft.screenshot ? change({ screenshot: null }) : fileInput.current?.click())}>
            {draft.screenshot ? 'Remove screenshot' : 'Add a screenshot'}
          </button>
          <input
            ref={fileInput}
            type="file"
            accept="image/*"
            hidden
            onChange={(e) => {
              attach(e.currentTarget.files?.[0]);
              // so picking the same file again adds it again
              e.currentTarget.value = '';
            }}
          />
        </div>
        {imageProblem && (
          <p class="status error" role="alert">
            {imageProblem}
          </p>
        )}
        {isPlus && (
          <p>
            <ProBadge isPro feature="priority_support" /> Your feedback gets priority support
          </p>
        )}
        <p class="hint feedback-disclosure">
          Sent with the page you're on and your browser version.{' '}
          <a href="/Privacy" target="_blank">
            Privacy policy
          </a>
        </p>
        {problem === 'failed' && (
          <p class="status error" role="alert">
            {FAILED} An ad blocker may be stopping it. Try again, or email <a href={feedbackEmailUrl(SUPPORT_EMAIL, subject.tabId)}>{SUPPORT_EMAIL}</a>.
          </p>
        )}
        <div class="actions">
          <button type="button" onClick={close}>
            Cancel
          </button>
          <button type="submit" class="primary" disabled={sending}>
            {sending ? 'Sending…' : 'Send'}
          </button>
        </div>
      </form>
    </Modal>
  );
}

/** A URL that shows `file` while the component is on screen, or null without one */
function useObjectUrl(file: File | null): string | null {
  const [url, setUrl] = useState<string | null>(null);
  useEffect(() => {
    if (!file) return;
    const created = URL.createObjectURL(file);
    setUrl(created);
    return () => {
      URL.revokeObjectURL(created);
      setUrl(null);
    };
  }, [file]);
  return url;
}

/** A button that opens the Send feedback form, with the feedback icon only when `compact` */
export function FeedbackButton({ subject, compact = false, class: className }: { subject?: FeedbackSubject; compact?: boolean; class?: string }) {
  return compact ? (
    <button type="button" class="icon-button" aria-label="Send feedback" title="Send feedback" onClick={() => openFeedback(subject)}>
      <Icon name="feedback" />
    </button>
  ) : (
    <button type="button" class={className} onClick={() => openFeedback(subject)}>
      Send feedback
    </button>
  );
}
