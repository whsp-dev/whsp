import { ApiError } from '$lib/api/client';
import { NewerVaultError, WhspCryptoError, WhspProtocol } from '$lib/crypto';
import { m } from '$lib/paraglide/messages';
import { PairingKeyMismatchError } from './pairing';
import {
	TOPIC_NAME_MAX,
	VaultEditError,
	WebhookUrlMissingError,
	WebhookUrlStoppedError,
	WebhookUrlUnsentError,
	type VaultEditProblem
} from './vault';

// What the app tells a person when something is refused. It goes by the server's `error` code (docs/PROTOCOL.md, Errors) and the
// status, never by the server's `message`, which is for people reading logs and may change.

/** What the person was doing, which decides what a key that won't open means. */
export type Doing =
	| 'sign-in'
	| 'sign-up'
	| 'recover'
	| 'vault'
	| 'pair'
	| 'send'
	| 'send-webhook'
	| 'delete'
	| 'delete-account'
	| 'load'
	| 'notifications';

/**
 * Whether a refused topic edit is about the name, so it goes under the name field rather than in the form's alert: a name that
 * won't do, one that's taken, or an account with no room for another topic (the app's `isAboutTheName`).
 */
export function isAboutTopicName(error: unknown): boolean {
	if (error instanceof VaultEditError) return true;
	return error instanceof ApiError && (error.code === 'topic_limit' || error.code === 'topic_taken');
}

export function vaultEditMessage(problem: VaultEditProblem): string {
	switch (problem) {
		case 'blank':
			return m.error_topic_name_blank();
		case 'too_long':
			return m.error_topic_name_too_long({ max: TOPIC_NAME_MAX });
		case 'taken':
			return m.error_topic_name_taken();
	}
}

/** Every pairing problem ends the same way: the terminal needs a fresh code, from this command. */
const LOGIN = 'whsp login';

export function pairingMismatch(): string {
	return m.error_pairing_mismatch({ command: LOGIN });
}

export function pairingTaken(): string {
	return m.error_pairing_taken({ command: LOGIN });
}

/**
 * What [errorMessage] says for [error] while [doing]. [sellsPro] is whether the server sells Pro (its config has the payment
 * links): only then does a refusal for the plan suggest upgrading.
 */
export function errorMessage(error: unknown, doing: Doing, { sellsPro = false }: { sellsPro?: boolean } = {}): string {
	if (error instanceof VaultEditError) return vaultEditMessage(error.problem);
	if (error instanceof NewerVaultError) return m.error_newer_vault();
	if (error instanceof PairingKeyMismatchError) return pairingMismatch();
	if (error instanceof WebhookUrlMissingError) return m.topic_webhook_url_missing();
	if (error instanceof WebhookUrlStoppedError) return m.error_webhook_url_stopped();
	if (error instanceof WebhookUrlUnsentError) return m.error_webhook_new_url_unsent();
	if (error instanceof WhspCryptoError) {
		return doing === 'recover'
			? m.error_recovery_key_malformed({ prefix: WhspProtocol.REC_PREFIX })
			: m.error_vault_undecryptable();
	}
	if (!(error instanceof ApiError)) return m.error_unexpected();
	switch (error.code) {
		case 'invalid_credentials':
			return doing === 'delete-account' ? m.error_wrong_password_delete() : m.error_invalid_credentials();
		case 'invalid_recovery_key':
			return m.error_invalid_recovery_key();
		case 'email_taken':
			return m.error_email_taken();
		case 'bad_email':
			return m.error_bad_email();
		case 'signup_closed':
			return m.error_signup_closed();
		case 'captcha_failed':
			return m.error_captcha_failed();
		case 'captcha_unavailable':
			return m.error_captcha_unavailable();
		case 'not_found':
			if (doing === 'delete') return m.error_message_gone();
			return doing === 'pair' ? m.error_pairing_expired({ command: LOGIN }) : byStatus(error);
		case 'unknown_topic':
			return m.error_unknown_topic();
		case 'bad_ttl':
			return m.error_bad_ttl();
		case 'pairing_taken':
		case 'pairing_not_minted':
			return pairingTaken();
		case 'invalid_token':
			return m.error_session_ended();
		case 'vault_conflict':
			return m.error_vault_conflict();
		case 'topic_disabled':
			return sellsPro
				? m.error_topic_disabled({ max: error.limit ?? WhspProtocol.MAX_TOPICS_PER_ACCOUNT })
				: m.error_topic_disabled_unsold({ max: error.limit ?? WhspProtocol.MAX_TOPICS_PER_ACCOUNT });
		case 'topic_limit':
			return m.error_topic_limit({ max: error.limit ?? WhspProtocol.MAX_TOPICS_PER_ACCOUNT });
		case 'daily_limit':
			return dailyLimit(error);
		case 'topic_taken':
			return m.error_topic_taken();
		case 'wrong_topic_kind':
			return m.error_wrong_topic_kind();
		case 'bad_payload':
			return m.error_bad_payload();
		case 'device_limit':
			return error.limit === null ? m.error_device_limit_unsaid() : m.error_device_limit({ max: error.limit });
		case 'bad_device':
			return m.error_push_refused();
		case 'payload_too_large':
			// A webhook's body is capped below what a sealed message holds, and is the one that counts when posting to its URL.
			if (doing === 'send-webhook') return m.error_message_too_large_webhook();
			return doing === 'send' ? m.error_message_too_large() : m.error_vault_too_large();
		case 'rate_limited':
			return rateLimited(error.retryAfterSeconds, doing === 'send' || doing === 'send-webhook');
		case 'server_busy':
			return m.error_server_busy();
		case 'unreachable':
			return m.error_unreachable();
		case 'bad_response':
			return m.error_bad_response();
		default:
			return byStatus(error);
	}
}

/** Too many requests: messages sent, or attempts at anything else, and how long to wait if the server said. */
function rateLimited(retryAfterSeconds: number | null, sending: boolean): string {
	if (retryAfterSeconds === null) {
		return sending ? m.error_rate_limited_send() : m.error_rate_limited();
	}
	const wait = waitFor(retryAfterSeconds);
	return sending ? m.error_rate_limited_send_retry_in({ wait }) : m.error_rate_limited_retry_in({ wait });
}

/** The account's topics took their messages for the day (UTC): how many, and how long until the next day, when the server says. */
function dailyLimit(error: ApiError): string {
	if (error.limit === null) return byStatus(error);
	return error.retryAfterSeconds === null
		? m.error_daily_limit({ max: error.limit })
		: m.error_daily_limit_retry_in({ max: error.limit, wait: waitFor(error.retryAfterSeconds) });
}

/** A code this app doesn't know yet: the status family says enough. */
function byStatus(error: ApiError): string {
	const requestId = error.requestId;
	if (error.status >= 500) {
		return requestId === null ? m.error_server_problem() : m.error_server_problem_request({ requestId });
	}
	return requestId === null
		? m.error_refused({ code: error.code })
		: m.error_refused_request({ code: error.code, requestId });
}

/** [seconds] as people say it: seconds under a minute and a half, minutes under an hour and a half, else hours and minutes. */
export function waitFor(seconds: number): string {
	if (seconds < 90) return m.error_wait_seconds({ seconds: Math.max(1, Math.ceil(seconds)) });
	const minutes = Math.ceil(seconds / 60);
	if (minutes < 90) return m.error_wait_minutes({ minutes });
	const hours = Math.floor(minutes / 60);
	return minutes % 60 === 0
		? m.error_wait_hours({ hours })
		: m.error_wait_hours_minutes({ hours, minutes: minutes % 60 });
}
