import { resolve } from '$app/paths';
import type { ResolvedPathname } from '$app/types';
import { localizeHref } from '$lib/paraglide/runtime';
import type { INDEXED_PAGES } from './pages';

/** Resolves and localises a site page route for the active locale. */
export function siteHref(path: (typeof INDEXED_PAGES)[number]): ResolvedPathname {
	return localizeHref(resolve(path)) as ResolvedPathname;
}
