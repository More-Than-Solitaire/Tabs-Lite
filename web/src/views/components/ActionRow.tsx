import type { ComponentChildren } from 'preact';
import { Icon, type IconName } from './Icon';

/** One line of a sheet: an icon, what it does and, smaller, more about it. A link with `href`, otherwise a button. */
export function ActionRow({
  icon,
  detail,
  href,
  onClick,
  danger = false,
  disabled,
  children,
}: {
  icon: IconName;
  detail?: ComponentChildren;
  href?: string;
  onClick?: () => void;
  /** Whether it's drawn as a warning, because it deletes something */
  danger?: boolean;
  disabled?: boolean;
  children: ComponentChildren;
}) {
  const className = danger ? 'action-row danger' : 'action-row';
  const content = (
    <>
      <Icon name={icon} />
      <span>
        {children}
        {detail && <small>{detail}</small>}
      </span>
    </>
  );
  return href ? (
    <a class={className} href={href} onClick={onClick}>
      {content}
    </a>
  ) : (
    <button type="button" class={className} disabled={disabled} onClick={onClick}>
      {content}
    </button>
  );
}
