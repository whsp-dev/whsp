import { resolve } from '$app/paths';
import type { ResolvedPathname } from '$app/types';
import { pairLinkOf, pairLinkSuffix, type LinkSuffix, type PairLink } from './pairing';

// The sign-in pages carry a pairing that sent the visitor to them (`?pair=` and `#pub=`, the key still only in the fragment) from
// one to the next, and go back to it once the vault is open.

export interface PairingReturn {
	/** The pairing being carried, if any. */
	pairing: PairLink | null;
	/** The query and fragment that a link to another sign-in page appends, to keep carrying it. */
	carry: LinkSuffix;
	/** Where to go once unlocked: the pairing, or the topics. */
	next: ResolvedPathname;
}

export function pairingReturn(url: URL): PairingReturn {
	const pairing = pairLinkOf(url, 'pair');
	if (pairing === null) return { pairing, carry: '', next: resolve('/app') };
	return { pairing, carry: pairLinkSuffix(pairing, 'pair'), next: resolve(`/app/pair${pairLinkSuffix(pairing)}`) };
}
