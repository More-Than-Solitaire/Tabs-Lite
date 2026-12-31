import { marked } from 'marked';
import { expect, test } from 'vitest';
import dmca from './content/dmca.md?raw';
import privacy from './content/privacy.md?raw';
import terms from './content/terms.md?raw';
import { addPolyfills } from './polyfills';

/** The content pages as `marked` renders them, with a reference link, which takes another path through it */
const render = () => [terms, dmca, privacy, '[a][b] [c]\n\n[b]: /x'].map((text) => marked.parse(text, { async: false }));

test('content pages render the same in browsers without Array.prototype.at and Object.hasOwn', () => {
  const expected = render();
  const at = Object.getOwnPropertyDescriptor(Array.prototype, 'at')!;
  const hasOwn = Object.getOwnPropertyDescriptor(Object, 'hasOwn')!;
  Reflect.deleteProperty(Array.prototype, 'at');
  Reflect.deleteProperty(Object, 'hasOwn');
  try {
    addPolyfills();
    expect(render()).toEqual(expected);
    expect([[1, 2, 3].at(-1), [1, 2, 3].at(0), [1].at(-2)]).toEqual([3, 1, undefined]);
    const listed = [];
    for (const key in [1]) listed.push(key);
    expect(listed).toEqual(['0']);
  } finally {
    Object.defineProperty(Array.prototype, 'at', at);
    Object.defineProperty(Object, 'hasOwn', hasOwn);
  }
});
