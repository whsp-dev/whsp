import { expect, test } from 'vitest';
import type { NotificationPayload } from '$lib/crypto';
import { getLocale, overwriteGetLocale, type Locale } from '$lib/paraglide/runtime';
import { matchesSearch, searchTerms } from './search';

function payload(over: Partial<NotificationPayload>): NotificationPayload {
	return { title: null, body: '', priority: 3, tags: [], click_url: null, actions: [], sent_at_ms: null, ...over };
}

test('a query is its words in lower case without accents', () => {
	expect(searchTerms('  Disk  FULL ')).toEqual(['disk', 'full']);
	expect(searchTerms('Café #NAS')).toEqual(['cafe', '#nas']);
	expect(searchTerms('   ')).toEqual([]);
	expect(searchTerms('#')).toEqual([]);
});

test('every word must be in the title the body or the tags', () => {
	const backup = payload({ title: 'Backup', body: 'nas-01 finished in 4 min', tags: ['nightly'] });
	expect(matchesSearch(backup, searchTerms('backup nas'))).toBe(true);
	expect(matchesSearch(backup, searchTerms('NIGHT'))).toBe(true);
	expect(matchesSearch(backup, searchTerms('backup failed'))).toBe(false);
	expect(matchesSearch(backup, [])).toBe(true);
});

test('a word starting with a hash must be a whole tag', () => {
	const tagged = payload({ body: 'ci passed', tags: ['CI', 'deploy'] });
	expect(matchesSearch(tagged, searchTerms('#ci'))).toBe(true);
	expect(matchesSearch(tagged, searchTerms('#dep'))).toBe(false);
	expect(matchesSearch(payload({ body: 'about #ci' }), searchTerms('#ci'))).toBe(false);
});

test('accents and case are ignored on both sides', () => {
	expect(matchesSearch(payload({ body: 'Résumé printed' }), searchTerms('resume'))).toBe(true);
	expect(matchesSearch(payload({ body: 'resume printed' }), searchTerms('RÉSUMÉ'))).toBe(true);
});

test('turkish dotted and dotless i match across locales', () => {
	const previous = getLocale;
	try {
		for (const locale of ['en-GB', 'tr' as Locale] as const) {
			overwriteGetLocale(() => locale);
			expect(matchesSearch(payload({ body: 'İstanbul' }), searchTerms('istanbul'))).toBe(true);
			expect(matchesSearch(payload({ body: 'İSTANBUL' }), searchTerms('istanbul'))).toBe(true);
			expect(matchesSearch(payload({ body: 'Işık' }), searchTerms('ışık'))).toBe(true);
			expect(matchesSearch(payload({ body: 'İstanbul' }), searchTerms('ISTANBUL'))).toBe(true);
		}
	} finally {
		overwriteGetLocale(previous);
	}
});
