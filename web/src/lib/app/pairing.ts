import type { PairingLookup } from '$lib/api/client';
import { normalizeUserCode, WhspProtocol } from '$lib/crypto';

// `whsp login` prints `/app/pair?code=XXXX-XXXX#pub=<cliPub>` (docs/PROTOCOL.md §5). The code goes to the server; the key rides in
// the fragment, which a browser never sends, so the page can check it against the server's copy and catch a substituted key.

/** What a pairing link names; either half may be missing from a link copied short. */
export interface PairLink {
	code: string | null;
	cliPublicKey: string | null;
}

/**
 * The pairing in [url]: the code from the query parameter [param] (`code` on /app/pair, `pair` on the sign-in pages that lead back
 * to it), the CLI's key from `#pub=`. Null when the URL names no pairing at all.
 */
export function pairLinkOf(url: URL, param = 'code'): PairLink | null {
	const code = url.searchParams.get(param)?.trim() ?? '';
	const cliPublicKey = new URLSearchParams(url.hash.replace(/^#/, '')).get('pub')?.trim() ?? '';
	if (code === '' && cliPublicKey === '') return null;
	return {
		code: code === '' ? null : normalizeUserCode(code),
		cliPublicKey: cliPublicKey === '' ? null : cliPublicKey
	};
}

/** What follows a path: nothing, or a query or a fragment. */
export type LinkSuffix = '' | `?${string}` | `#${string}`;

/** The query and fragment that carry [link] under [param], to append to a path. The key stays in the fragment. */
export function pairLinkSuffix(link: PairLink, param = 'code'): LinkSuffix {
	const fragment = link.cliPublicKey === null ? '' : (`#pub=${link.cliPublicKey}` as const);
	if (link.code === null) return fragment;
	return `?${new URLSearchParams({ [param]: link.code }).toString()}${fragment}`;
}

/** Whether [key] is shaped like a CLI's pairing key, so a link cut short says so instead of claiming a mismatch. */
export function looksLikePairingKey(key: string): boolean {
	return (
		key.startsWith(WhspProtocol.PAIR_PUB_PREFIX) &&
		/^[A-Za-z0-9_-]{87}$/.test(key.slice(WhspProtocol.PAIR_PUB_PREFIX.length))
	);
}

/** What the page can offer for a pairing the server described. */
export type PairingCheck = 'ready' | 'mismatch' | 'taken';

export function checkPairing(lookup: PairingLookup, cliPublicKey: string): PairingCheck {
	if (lookup.cli_public_key !== cliPublicKey) return 'mismatch';
	return lookup.status === 'pending' ? 'ready' : 'taken';
}

/** The server holds another key for this code than the link carries: something swapped one of them. Nothing was sent. */
export class PairingKeyMismatchError extends Error {
	override readonly name = 'PairingKeyMismatchError';

	constructor() {
		super('The pairing key in the link is not the one the server holds');
	}
}
