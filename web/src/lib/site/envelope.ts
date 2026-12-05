import type { Bytes } from '$lib/crypto';

// The landing page's view of a sealed envelope (docs/PROTOCOL.md §2): its bytes in hex, split into the parts the relay pane colours.
//   0x01 || u16_be(len(ephRawPub)) || ephRawPub || iv(12) || ciphertext || tag(16)

export type EnvelopePartKind = 'header' | 'key' | 'nonce' | 'ciphertext' | 'tag';

export interface EnvelopePart {
	kind: EnvelopePartKind;
	hex: string;
	/** Bytes left out after [hex] by {@link cropParts}. */
	elided?: number;
}

const IV_BYTES = 12;
const TAG_BYTES = 16;
const HEX = '0123456789abcdef';

const hexOf = (bytes: Bytes): string => Array.from(bytes, (b) => b.toString(16).padStart(2, '0')).join('');

/** The envelope's parts in order; an envelope too short to hold them all is shown whole as ciphertext. */
export function envelopeParts(envelope: Bytes): EnvelopePart[] {
	const keyLength = ((envelope[1] ?? 0) << 8) | (envelope[2] ?? 0);
	const keyEnd = 3 + keyLength;
	const tagStart = envelope.length - TAG_BYTES;
	if (tagStart < keyEnd + IV_BYTES) return [{ kind: 'ciphertext', hex: hexOf(envelope) }];
	return [
		{ kind: 'header', hex: hexOf(envelope.subarray(0, 3)) },
		{ kind: 'key', hex: hexOf(envelope.subarray(3, keyEnd)) },
		{ kind: 'nonce', hex: hexOf(envelope.subarray(keyEnd, keyEnd + IV_BYTES)) },
		{ kind: 'ciphertext', hex: hexOf(envelope.subarray(keyEnd + IV_BYTES, tagStart)) },
		{ kind: 'tag', hex: hexOf(envelope.subarray(tagStart)) }
	];
}

/**
 * The parts with each kind in [keep] cut to its first [keep] bytes, the rest counted in `elided`, so the relay pane stays the
 * same size whatever the message.
 */
export function cropParts(
	parts: readonly EnvelopePart[],
	keep: Partial<Record<EnvelopePartKind, number>>
): EnvelopePart[] {
	return parts.map((part) => {
		const bytes = keep[part.kind];
		const length = part.hex.length / 2;
		if (bytes === undefined || length <= bytes) return part;
		return { ...part, hex: part.hex.slice(0, bytes * 2), elided: length - bytes };
	});
}

/**
 * The parts with only the first [shown] hex digits real and the rest noise, for the reveal animation. [random] gives a number in
 * [0, 1), like `Math.random`.
 */
export function revealParts(parts: readonly EnvelopePart[], shown: number, random: () => number): EnvelopePart[] {
	let at = 0;
	return parts.map((part) => {
		let out = '';
		for (const digit of part.hex) {
			out += at < shown ? digit : HEX.charAt(Math.floor(random() * HEX.length));
			at++;
		}
		return { ...part, hex: out };
	});
}
