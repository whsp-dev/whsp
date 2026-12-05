/** A key, envelope or payload that is malformed, or that does not open with the key given (wrong key, or changed in transit). */
export class WhspCryptoError extends Error {
	override readonly name = 'WhspCryptoError';
}

/** Throws a [WhspCryptoError] with [message] unless [condition] holds (Kotlin's `require`). */
export function check(condition: boolean, message: string): asserts condition {
	if (!condition) throw new WhspCryptoError(message);
}
