/**
 * Whether the fret pad shows while a staff is being written in, or gives way to a keyboard (the app's
 * `FretPadDisplay`): `shown` until a keyboard is used, `replaced` by a message then, `hidden` once that's closed,
 * and `kept` if the user asked for it back.
 */
export type FretPadDisplay = 'shown' | 'replaced' | 'hidden' | 'kept';

/** Whether the pad itself shows */
export const showsPad = (display: FretPadDisplay) => display === 'shown' || display === 'kept';

/** What `display` is once a key is typed on a keyboard */
export const afterTyping = (display: FretPadDisplay): FretPadDisplay => (display === 'shown' ? 'replaced' : display);

/** Keys that are only held with others */
const MODIFIERS = ['Shift', 'Control', 'Alt', 'AltGraph', 'Meta', 'CapsLock'];

/**
 * Whether a key press is from a keyboard rather than one on the screen, which only types in text fields
 * (`inTextField`) of touch screens
 */
export const isKeyboardTyping = (key: string, inTextField: boolean, touchScreen: boolean) => !MODIFIERS.includes(key) && !(inTextField && touchScreen);
