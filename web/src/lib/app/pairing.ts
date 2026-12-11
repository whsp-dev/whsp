import type { PairingLookup } from '$lib/api/client';
import { normalizeUserCode, WhspProtocol } from '$lib/crypto';

// `whsp login` prints `/app/pair?code=XXXX-XXXX#pub=<cliPub>&name=<name>` (docs/PROTOCOL.md §5). The code goes to the server; the
// key and the CLI's name ride in the fragment, which a browser never sends, so the page can check the key against the server's copy
// and catch a substituted one, and show the name the server never learns.

/** The longest CLI name the page shows, in UTF-16 units, as `whsp login --name` takes. */
const MAX_CLI_NAME = 64;

/** What the page calls a CLI whose link has no name (an older one), as the server named it before. */
export const UNNAMED_CLI = 'whsp-cli';

/** What a pairing link names; any part may be missing from a link copied short. */
export interface PairLink {
	code: string | null;
	cliPublicKey: string | null;
	deviceName: string | null;
}

/**
 * The pairing in [url]: the code from the query parameter [param] (`code` on /app/pair, `pair` on the sign-in pages that lead back
 * to it), the CLI's key from `#pub=` and its name from `&name=`. Null when the URL names no pairing at all.
 */
export function pairLinkOf(url: URL, param = 'code'): PairLink | null {
	const code = url.searchParams.get(param)?.trim() ?? '';
	const fragment = new URLSearchParams(url.hash.replace(/^#/, ''));
	const cliPublicKey = fragment.get('pub')?.trim() ?? '';
	if (code === '' && cliPublicKey === '') return null;
	const deviceName = cliNameOf(fragment.get('name') ?? '');
	return {
		code: code === '' ? null : normalizeUserCode(code),
		cliPublicKey: cliPublicKey === '' ? null : cliPublicKey,
		deviceName: deviceName === '' ? null : deviceName
	};
}

/** [raw] as the page shows a CLI's name: without control characters, trimmed, and no longer than the CLI allows. */
function cliNameOf(raw: string): string {
	return raw
		.replace(/\p{Cc}/gu, '')
		.trim()
		.slice(0, MAX_CLI_NAME)
		.trim();
}

/** What follows a path: nothing, or a query or a fragment. */
export type LinkSuffix = '' | `?${string}` | `#${string}`;

/** The query and fragment that carry [link] under [param], to append to a path. The key and the name stay in the fragment. */
export function pairLinkSuffix(link: PairLink, param = 'code'): LinkSuffix {
	const parts: Record<string, string> = {};
	if (link.cliPublicKey !== null) parts.pub = link.cliPublicKey;
	if (link.deviceName !== null) parts.name = link.deviceName;
	const fields = new URLSearchParams(parts).toString();
	const fragment = fields === '' ? '' : (`#${fields}` as const);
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
