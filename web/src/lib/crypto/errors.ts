/** A key, envelope or payload that is malformed, or that does not open with the key given (wrong key, or changed in transit). */
export class WhspCryptoError extends Error {
	override readonly name = 'WhspCryptoError';
}

/** Throws a [WhspCryptoError] with [message] unless [condition] holds (Kotlin's `require`). */
export function check(condition: boolean, message: string): asserts condition {
	if (!condition) throw new WhspCryptoError(message);
}

/**
 * A vault of [version], newer than this client knows, that it was asked to write: it reads such a vault, never writes it
 * (docs/PROTOCOL.md §4). Kotlin's `NewerVaultException`.
 */
export class NewerVaultError extends Error {
	override readonly name = 'NewerVaultError';

	constructor(readonly version: number) {
		super(`The vault is version ${version}, newer than this client's: it is read, never written`);
	}
}
