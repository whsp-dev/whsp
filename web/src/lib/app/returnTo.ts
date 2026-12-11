import { resolve } from '$app/paths';
import type { ResolvedPathname } from '$app/types';
import { pairLinkOf, pairLinkSuffix, type LinkSuffix, type PairLink } from './pairing';

// The sign-in pages carry where the visitor was going from one to the next, and go there once the vault is open: a pairing that
// sent them (`?pair=`, and `#pub=` and `&name=` still only in the fragment), or the app page that needed an open vault (`?next=`).

/** The query parameter that carries the app page to go back to. */
export const RETURN_PARAM = 'next';

// Pages that only lead to an open vault: going back to one would end where it started.
const SIGNED_OUT_PAGES = ['/app/sign-in', '/app/sign-up', '/app/recover'] as const;

/**
 * [raw] if it is a path of this app's own (`/app` or under it, with any query and fragment), else null: whatever the query says,
 * signing in never leads off the app, to another site (`https://…`, `//host`, `/\host`) or to another part of this one.
 */
export function appPathOf(raw: string | null): string | null {
	if (raw === null || !raw.startsWith('/') || raw.startsWith('//') || /[\\\s\p{Cc}]/u.test(raw)) return null;
	const origin = 'https://whsp.invalid';
	let url: URL;
	try {
		url = new URL(raw, origin);
	} catch {
		return null;
	}
	if (url.origin !== origin) return null;
	if (!within(url.pathname, resolve('/app'))) return null;
	if (SIGNED_OUT_PAGES.some((path) => within(url.pathname, resolve(path)))) return null;
	return `${url.pathname}${url.search}${url.hash}`;
}

/** Whether [pathname] is [root] or a page under it. */
function within(pathname: string, root: string): boolean {
	return pathname === root || pathname.startsWith(`${root}/`);
}

/** Where [url] is in the app, as a sign-in link should carry it: null for the inbox, where signing in leads anyway. */
function returnPathOf(url: URL): string | null {
	const path = appPathOf(`${url.pathname}${url.search}${url.hash}`);
	return path === resolve('/app') ? null : path;
}

/** The sign-in page, carrying [url] (the page that needs an open vault) so signing in comes back to it. */
export function signInHref(url: URL): ResolvedPathname {
	const back = returnPathOf(url);
	if (back === null) return resolve('/app/sign-in');
	return resolve(`/app/sign-in?${new URLSearchParams({ [RETURN_PARAM]: back }).toString()}`);
}

export interface ReturnTo {
	/** The pairing being carried, if any. */
	pairing: PairLink | null;
	/** The query and fragment that a link to another sign-in page appends, to keep carrying it. */
	carry: LinkSuffix;
	/** Where to go once unlocked: the pairing, the page that sent the visitor to sign in, or the inbox. */
	next: ResolvedPathname;
}

/** What the sign-in page at [url] carries, and where it leads. */
export function returnTo(url: URL): ReturnTo {
	const pairing = pairLinkOf(url, 'pair');
	if (pairing !== null) {
		return { pairing, carry: pairLinkSuffix(pairing, 'pair'), next: resolve(`/app/pair${pairLinkSuffix(pairing)}`) };
	}
	const back = appPathOf(url.searchParams.get(RETURN_PARAM));
	if (back === null || back === resolve('/app')) return { pairing, carry: '', next: resolve('/app') };
	// A checked path of the app's own, already resolved against its base.
	return {
		pairing,
		carry: `?${new URLSearchParams({ [RETURN_PARAM]: back }).toString()}`,
		next: back as ResolvedPathname
	};
}
