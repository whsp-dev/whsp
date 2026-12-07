// What's new (design/changelog.md): the web's releases, written from changelog/ into releases.ts, and which of them this browser
// hasn't shown yet. "Seen" is the newest release shown here, kept in localStorage and never sent anywhere: a release is named by
// its date, so anything named later is new. A browser with nothing kept is new to whsp, and nothing is new to it; one that
// came before the first release keeps '', before every date.
import { RELEASES, SENTENCES, type Change, type Release } from './releases';

export type { Change, ChangeKind, Release } from './releases';

export const SEEN_KEY = 'whsp.changes.seen';
/** The most a pop-up lists before it counts the rest. */
export const POPUP_MAX = 3;

/** The releases named after [seen], newest first; none when [seen] is null (nothing was kept). */
export function unseenReleases(seen: string | null, releases: readonly Release[] = RELEASES): readonly Release[] {
	return seen === null ? [] : releases.filter((release) => release.id > seen);
}

/** What the pop-up lists: the unseen notable changes, at most [POPUP_MAX], and how many other changes came with them. */
export function popupChanges(unseen: readonly Release[]): { shown: readonly Change[]; more: number } {
	const all = unseen.flatMap((release) => release.changes);
	const shown = all.filter((change) => change.notable).slice(0, POPUP_MAX);
	return { shown, more: all.length - shown.length };
}

/** A change's sentence in [locale]: every locale has every one (scripts/sync-changelog.mjs checks). */
export function sentence(change: Change, locale: string): string {
	return SENTENCES[locale]?.[change.id] ?? '';
}

/**
 * On the app's first load here, keeps what this browser has seen if it kept nothing: a browser that signed in before ([hadAccount])
 * came before the change log and keeps '', so every release shows once; a new one keeps the newest, as nothing is new to it.
 */
export function startSeen(hadAccount: boolean, storage: Storage | null = browserStorage()): void {
	if (readSeen(storage) !== null) return;
	writeSeen(hadAccount ? '' : (newestRelease()?.id ?? ''), storage);
}

/** The newest release, or null before the first. */
export function newestRelease(releases: readonly Release[] = RELEASES): Release | null {
	return releases[0] ?? null;
}

/** The kept "seen", or null when nothing is kept or storage is off (a private window may refuse it). */
export function readSeen(storage: Storage | null = browserStorage()): string | null {
	try {
		return storage?.getItem(SEEN_KEY) ?? null;
	} catch {
		return null;
	}
}

/** Keeps [id] as seen; does nothing where storage is off. */
export function writeSeen(id: string, storage: Storage | null = browserStorage()): void {
	try {
		storage?.setItem(SEEN_KEY, id);
	} catch {
		// Storage refused: the pop-up may show again, which is all this costs.
	}
}

function browserStorage(): Storage | null {
	return typeof localStorage === 'undefined' ? null : localStorage;
}
