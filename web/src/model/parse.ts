/** Reading values of unknown shape: Firestore documents, stored JSON and imported files. */

export function isObject(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null && !Array.isArray(value);
}

/** `value` if it's a string, or `''`. */
export function str(value: unknown): string {
  return typeof value === 'string' ? value : '';
}

/** The strings in `value` if it's an array, or none. */
export function strings(value: unknown): string[] {
  return Array.isArray(value) ? value.filter((v): v is string => typeof v === 'string') : [];
}
