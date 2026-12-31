/**
 * Built-ins that browsers before Chrome 92 and 93 (and Safari 15.4) lack, and `marked`, which renders the content
 * pages, needs (Sentry WEB-6). `main.tsx` imports this first, so they're there before anything else runs.
 */

/** Adds `value` as `target[name]` if the browser lacks it; not enumerable, or `for…in` over an array would list it */
function polyfill(target: object, name: string, value: unknown): void {
  if (name in target) return;
  Object.defineProperty(target, name, { value, writable: true, configurable: true });
}

/** Adds the built-ins this browser lacks; does nothing in current ones */
export function addPolyfills(): void {
  polyfill(Array.prototype, 'at', function at(this: unknown[], index: number) {
    const i = Math.trunc(index) || 0;
    return this[i < 0 ? this.length + i : i];
  });

  polyfill(Object, 'hasOwn', (object: object, key: PropertyKey) => Object.prototype.hasOwnProperty.call(object, key));
}

addPolyfills();
