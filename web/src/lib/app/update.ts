import { WHSP_CLIENT } from '$lib/api/client';

// A tab older than what the server now wants (docs/PROTOCOL.md §3, design/force-update.md): a vault newer than it knows, or an
// `update_required` refusal. The server always serves the current web, so a reload is the update. Once per build, though: were the
// server's web itself older than the vault, every reload would find the same vault again.

const RELOADED_FOR = 'whsp.reloadedFor';

/** This tab's session storage, or null where the browser refuses it (a private window may). */
function tabStorage(): Storage | null {
	try {
		return typeof sessionStorage === 'undefined' ? null : sessionStorage;
	} catch {
		return null;
	}
}

/**
 * Reloads the page to get the current web, unless this build already did in this tab (or the tab can't remember that it did):
 * true when it reloads, so the caller waits for the page to go; false when it doesn't, so the caller says why instead.
 */
export function reloadForUpdate(
	storage: Storage | null = tabStorage(),
	reload: () => void = () => location.reload(),
	build: string = WHSP_CLIENT
): boolean {
	if (storage === null) return false;
	try {
		if (storage.getItem(RELOADED_FOR) === build) return false;
		storage.setItem(RELOADED_FOR, build);
	} catch {
		return false;
	}
	reload();
	return true;
}
