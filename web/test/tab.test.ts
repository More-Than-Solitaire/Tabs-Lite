import { describe, expect, it } from 'vitest';
import { toTab, withDefaults } from '../src/model/tab';

describe('toTab', () => {
  it('reads a tabs document', () => {
    const tab = toTab({
      id: 't1',
      song_id: 's1',
      song_name: 'Song',
      artist_name: 'Artist',
      capo: '2',
      votes: 12,
      status: 'private',
      readers: ['u1', 7, 'u2'],
      shared_via: ['p1'],
      contributor: { user_id: 'u1' },
    });
    expect(tab).toMatchObject({ id: 't1', songId: 's1', songName: 'Song', artistName: 'Artist', capo: 2, votes: 12 });
    expect(tab).toMatchObject({ status: 'private', readers: ['u1', 'u2'], sharedVia: ['p1'], contributorUid: 'u1' });
  });

  it('uses the document ID when the document has no id field', () => {
    expect(toTab({ song_name: 'Song' }, 'doc1').id).toBe('doc1');
    expect(toTab({ id: 't1' }, 'doc1').id).toBe('t1');
  });

  it('leaves a status it does not know blank', () => {
    expect(toTab({ status: 'approved' }).status).toBe('approved');
    expect(toTab({ status: 'rejected' }).status).toBe('rejected');
    expect(toTab({ status: 'something new' }).status).toBe('');
    expect(toTab({}).status).toBe('');
  });
});

describe('withDefaults', () => {
  it('fills in the fields an older saved copy lacks', () => {
    const tab = withDefaults({ id: 't1', content: 'la', capo: 3 });
    expect(tab).toMatchObject({ id: 't1', content: 'la', capo: 3, status: '', readers: [], sharedVia: [], contributorUid: '', songName: '' });
  });
});
