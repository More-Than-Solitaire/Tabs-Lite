import { useEffect, useState } from 'preact/hooks';
import { Modal } from './Modal';

/** Something to ask before doing it */
interface Question {
  title: string;
  /** What happens then */
  text: string;
  /** The button that goes ahead, which says what it does */
  action: string;
  /** The button that doesn't; Cancel by default */
  cancel?: string;
  /** Whether it deletes or gives up something */
  danger?: boolean;
}

/** The question being asked, and what to call with the answer */
type Asked = Question & { answer: (yes: boolean) => void };

let listener: ((asked: Asked) => void) | null = null;

/** Asks `question` in a dialog. Resolves with whether the user went ahead; closing the dialog any way is a no. */
export function askToConfirm(question: Question): Promise<boolean> {
  return new Promise((resolve) => {
    if (listener) listener({ ...question, answer: resolve });
    else resolve(false);
  });
}

/** Where `askToConfirm`'s questions show. The app has one. */
export function ConfirmDialog() {
  const [asked, setAsked] = useState<Asked | null>(null);
  useEffect(() => {
    listener = setAsked;
    return () => void (listener = null);
  }, []);
  if (!asked) return null;
  const answer = (yes: boolean) => {
    setAsked(null);
    asked.answer(yes);
  };
  return (
    <Modal title={asked.title} onClose={() => answer(false)}>
      <p>{asked.text}</p>
      <div class="actions">
        <button type="button" onClick={() => answer(false)}>
          {asked.cancel ?? 'Cancel'}
        </button>
        <button type="button" class={asked.danger ? 'danger' : 'primary'} onClick={() => answer(true)}>
          {asked.action}
        </button>
      </div>
    </Modal>
  );
}
