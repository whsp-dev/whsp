import { ApiError } from '$lib/api/client';
import { NewerVaultError, WhspCryptoError, WhspProtocol } from '$lib/crypto';
import { PairingKeyMismatchError } from './pairing';
import { TOPIC_NAME_MAX, VaultEditError, type VaultEditProblem } from './vault';

// What the app tells a person when something is refused. It goes by the server's `error` code (docs/PROTOCOL.md, Errors) and the
// status, never by the server's `message`, which is for people reading logs and may change.

/** What the person was doing, which decides what a key that won't open means. */
export type Doing =
	'sign-in' | 'sign-up' | 'recover' | 'vault' | 'pair' | 'send' | 'delete' | 'delete-account' | 'load';

/** What the app says about a vault a newer whsp wrote, which it reads but never saves. */
export const NEWER_VAULT =
	'Your vault was saved by a newer version of whsp. Your topics and keys are here to read and copy, but changing them needs that newer version: update whsp, then reload.';

export function vaultEditMessage(problem: VaultEditProblem): string {
	switch (problem) {
		case 'newer_vault':
			return NEWER_VAULT;
		case 'blank':
			return 'Give the topic a name.';
		case 'too_long':
			return `Keep the name to ${TOPIC_NAME_MAX} characters.`;
		case 'taken':
			return 'You already have a topic with that name.';
	}
}

/** Every pairing problem ends the same way: the terminal needs a fresh code. */
const NEW_CODE = 'Run whsp login again for a new code.';

export const PAIRING_MISMATCH =
	'The key in this link isn’t the one the server holds for this code, so nothing was sent. Check that the link is the one your terminal printed. ' +
	NEW_CODE;

export const PAIRING_TAKEN = `This sign-in was already approved, here or in another tab. ${NEW_CODE}`;

export function errorMessage(error: unknown, doing: Doing): string {
	if (error instanceof VaultEditError) return vaultEditMessage(error.problem);
	if (error instanceof NewerVaultError) return NEWER_VAULT;
	if (error instanceof PairingKeyMismatchError) return PAIRING_MISMATCH;
	if (error instanceof WhspCryptoError) {
		return doing === 'recover'
			? 'That isn’t a whsp recovery key: it starts with whsp_rec_ and runs 52 characters.'
			: 'Your vault couldn’t be decrypted on this device.';
	}
	if (!(error instanceof ApiError)) return 'Something went wrong here. Reload the page and try again.';
	switch (error.code) {
		case 'invalid_credentials':
			return doing === 'delete-account'
				? 'That isn’t your password, so nothing was deleted.'
				: 'That email and password don’t match an account.';
		case 'invalid_recovery_key':
			return 'That email and recovery key don’t match an account.';
		case 'email_taken':
			return 'There’s already an account with this email. Sign in instead.';
		case 'bad_email':
			return 'That doesn’t look like an email address.';
		case 'signup_closed':
			return 'Sign-up is closed on this server.';
		case 'captcha_failed':
			return 'The human check didn’t pass. Try it again.';
		case 'captcha_unavailable':
			return 'The human check can’t be reached right now. Try again in a minute.';
		case 'not_found':
			if (doing === 'delete') return 'That message is already gone from the server.';
			return doing === 'pair'
				? `This code has expired or was already used: codes last 10 minutes and work once. ${NEW_CODE}`
				: byStatus(error);
		case 'unknown_topic':
			return 'This topic isn’t on the server any more: it was removed, here or on another device.';
		case 'bad_ttl':
			return 'This server doesn’t keep messages that long. Pick a shorter time.';
		case 'pairing_taken':
		case 'pairing_not_minted':
			return PAIRING_TAKEN;
		case 'invalid_token':
			return 'Your session has ended. Sign in again.';
		case 'vault_conflict':
			return 'Your topics kept changing on another device. Try again.';
		case 'topic_limit':
			return `This account has ${WhspProtocol.MAX_TOPICS_PER_ACCOUNT} topics, the most it can hold. Delete one to add another.`;
		case 'topic_taken':
			return 'That topic belongs to another account. Try adding it again.';
		case 'payload_too_large':
			return doing === 'send'
				? 'This message is too large to send: keep it under about 48 KB.'
				: 'Your vault is too large to save.';
		case 'rate_limited': {
			const what = doing === 'send' ? 'Too many messages sent from here.' : 'Too many attempts.';
			return error.retryAfterSeconds === null
				? `${what} Wait a moment and try again.`
				: `${what} Try again in ${waitFor(error.retryAfterSeconds)}.`;
		}
		case 'server_busy':
			return 'The server is busy right now. Try again in a moment.';
		case 'unreachable':
			return 'The server can’t be reached. Check your connection and try again.';
		case 'bad_response':
			return 'The server sent an answer this app doesn’t understand.';
		default:
			return byStatus(error);
	}
}

/** A code this app doesn't know yet: the status family says enough. */
function byStatus(error: ApiError): string {
	const request = error.requestId === null ? '' : ` (request ${error.requestId})`;
	if (error.status >= 500) return `The server ran into a problem${request}. Try again shortly.`;
	return `The server refused this: ${error.code}${request}.`;
}

function waitFor(seconds: number): string {
	if (seconds < 90) return `${Math.max(1, Math.ceil(seconds))} s`;
	return `${Math.ceil(seconds / 60)} min`;
}
