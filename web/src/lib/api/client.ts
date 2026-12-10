// The account, vault and pairing routes of docs/PROTOCOL.md §3 to §5, as the browser calls them. Nothing here sees a password or a key
// that opens anything: the requests carry only what the crypto in $lib/crypto already derived, wrapped or encrypted.

import { WhspProtocol } from '$lib/crypto/protocol';
import type { ServerClock } from './serverClock';

/** `GET /v1/config`. */
export interface ServerConfig {
	version: number;
	allow_signup: boolean;
	turnstile_site_key: string | null;
	/** The server's VAPID public key, which a browser subscribes to web push with (docs/PROTOCOL.md §4, Push); null from an older one. */
	web_push_key: string | null;
	/**
	 * The caps every account here has (docs/PROTOCOL.md §3): topics, devices getting push (null: none), messages a UTC day (null:
	 * none), and the longest a message is kept. An older server that doesn't say has the protocol's defaults, except for devices:
	 * that cap is only ever the server's, and one it doesn't give is none.
	 */
	max_topic_count: number;
	max_device_count: number | null;
	max_daily_message_count: number | null;
	max_ttl_seconds: number;
	/**
	 * The oldest whsp each platform may run here (docs/PROTOCOL.md §3; null: no minimum). The web has none: the server always
	 * serves the current one.
	 */
	min_versions: MinVersions;
	/** Where to buy Pro by the month and by the year (docs/PROTOCOL.md §6, Plans); null on a server that sells nothing. */
	upgrade_monthly_url: string | null;
	upgrade_yearly_url: string | null;
}

/** `GET /v1/account`: the account's plan and the caps it gives (docs/PROTOCOL.md §6, Plans), with what it uses of them. */
export interface AccountStatus {
	account_id: string;
	email: string;
	plan: 'free' | 'pro';
	/** The end of the period paid for; null when the account never paid. */
	plan_ends_at_ms: number | null;
	/** Whether a live subscription pays for the next period. */
	renews: boolean;
	/** Pro given by the server without a payment (`WHSP_PRO_EMAILS`, or the admin). */
	plan_granted: boolean;
	max_topic_count: number;
	max_device_count: number | null;
	max_daily_message_count: number | null;
	max_ttl_seconds: number;
	topic_count: number;
	today_message_count: number;
	/** Only the server's admin (`WHSP_ADMIN_EMAIL`) reads the account list. */
	admin: boolean;
}

/** One account in the admin's list (`GET /v1/admin/accounts`): metadata and counts, never a vault, key or message. */
export interface AdminAccount {
	id: string;
	email: string;
	created_at_ms: number;
	last_active_at_ms: number | null;
	plan: 'free' | 'pro';
	interval: 'month' | 'year' | null;
	plan_ends_at_ms: number | null;
	renews: boolean;
	plan_granted: boolean;
	stripe_customer_id: string | null;
	topic_count: number;
	device_count: number;
	day_message_count: number;
	week_message_count: number;
	month_message_count: number;
}

/** Every account together, for the top of the admin page. */
export interface AdminTotals {
	account_count: number;
	pro_account_count: number;
	monthly_count: number;
	yearly_count: number;
	topic_count: number;
	device_count: number;
	day_message_count: number;
	week_message_count: number;
	month_message_count: number;
}

/**
 * A payment Stripe reported that no account holds: a checkout no account matched, or ([account_deleted]) one whose account was
 * deleted since. Either way it's refunded in Stripe: signing up later doesn't match it.
 */
export interface AdminPayment {
	id: string;
	customer_id: string | null;
	amount_cents: number | null;
	currency: string | null;
	paid_at_ms: number;
	account_deleted: boolean;
}

/** A Stripe subscription still billing whose account was deleted: the admin cancels it in Stripe. */
export interface AdminSubscription {
	id: string;
	customer_id: string | null;
}

export interface AdminAccountList {
	accounts: AdminAccount[];
	totals: AdminTotals;
	unmatched_payments: AdminPayment[];
	live_deleted_subscriptions: AdminSubscription[];
}

/** `/v1/config`'s `min_versions`: each platform's minimum, `major.minor.patch`, or null for none. */
export interface MinVersions {
	android: string | null;
	ios: string | null;
	cli: string | null;
	bridge: string | null;
}

/**
 * What `POST /v1/hook/{token}` takes as JSON (docs/PROTOCOL.md §3): a title or a body, the rest optional, and how long to keep it,
 * which the server reads and doesn't seal.
 */
export interface WebhookMessage {
	title?: string;
	body?: string;
	priority?: number;
	tags?: string[];
	click_url?: string;
	actions?: { label: string; url: string }[];
	ttl_seconds?: number;
}

/**
 * `PUT /v1/account/devices/{deviceId}` for a browser: its push subscription, its name sealed with the vault key (`sealDeviceName`),
 * and the topics it wants no push for.
 */
export interface BrowserDevice {
	platform: 'web';
	push_token: string;
	sealed_name: string;
	muted_topic_ids: string[];
	web_push_keys: { p256dh: string; auth: string };
}

/**
 * One of the account's devices in `GET /v1/account/devices` (docs/PROTOCOL.md §4, Devices): `android`, `ios` or `web`, its sealed
 * name (null when it has none), when it was first registered, last registered again (last active) and when the sweep deletes it.
 */
export interface AccountDevice {
	id: string;
	platform: string;
	sealed_name: string | null;
	created_at_ms: number;
	registered_at_ms: number;
	expires_at_ms: number;
}

/** `GET /v1/account/devices`: the devices, most recently active first, and the most the account may register (null: no cap). */
export interface AccountDeviceList {
	devices: AccountDevice[];
	max_device_count: number | null;
}

/**
 * What this web is, for the server (`Whsp-Client`, docs/PROTOCOL.md §3): `web/` and whsp's version. Sent on every request, so the
 * server can tell it from a client older than the header; the web has no minimum of its own.
 */
export const WHSP_CLIENT = `web/${__WHSP_VERSION__}`;

/**
 * A topic the account registered (`GET /v1/account/topics`): a webhook topic with what the server keeps of its token, the hash a
 * client compares with its vault's (docs/PROTOCOL.md §1). A kind this client doesn't know reads as sealed: it has no token to check.
 */
export type AccountTopic = (
	{ topic_id: string; kind: 'sealed' } | { topic_id: string; kind: 'webhook'; webhook_token_hash: string }
) & {
	/** Paused: past the account's plan's topic cap, counted from its oldest (docs/PROTOCOL.md §6, Plans). */
	disabled: boolean;
};

/** The server's copy of a vault: ciphertext and both wrapped keys, with the revision a save must name. */
export interface EncryptedVaultRecord {
	revision: number;
	encrypted_vault: string;
	password_wrapped_key: string;
	recovery_wrapped_key: string;
	updated_at_ms: number;
}

/** What sign-up, sign-in and a finished recovery answer. */
export interface AuthSession {
	account_id: string;
	email: string;
	token: string;
	vault: EncryptedVaultRecord;
}

export interface RecoveryChallenge {
	account_id: string;
	email: string;
	vault: EncryptedVaultRecord;
}

export interface SignupRequest {
	email: string;
	auth_key: string;
	recovery_auth_key: string;
	encrypted_vault: string;
	password_wrapped_key: string;
	recovery_wrapped_key: string;
	turnstile_token: string | null;
}

export interface RecoveryCompleteRequest {
	email: string;
	recovery_auth_key: string;
	new_auth_key: string;
	new_recovery_auth_key: string;
	encrypted_vault: string;
	new_password_wrapped_key: string;
	new_recovery_wrapped_key: string;
}

/** `GET /v1/auth/device/lookup`: the server's copy of a CLI's pairing, for the browser to show and to check `#pub=` against. */
export interface PairingLookup {
	pairing_id: string;
	user_code: string;
	device_name: string;
	cli_public_key: string;
	expires_at_ms: number;
	/** `pending` until a browser mints the CLI's token, `approving` until it sends the sealed bundle, then `approved`. */
	status: string;
}

/** `POST /v1/auth/device/mint-token`: the CLI's own session token, which only the sealed bundle carries to it. */
export interface MintedCliToken {
	cli_session_token: string;
	cli_public_key: string;
	pairing_id: string;
}

/** What a publisher sends to `POST /v1/topics/{topicId}`: the sealed payload, and the two fields the relay reads. */
export interface PublishEnvelope {
	version: number;
	ciphertext: string;
	ttl_seconds: number;
	priority: number;
}

/** A message as the relay stores and sends it: its ciphertext, and what the relay itself knows of it. */
export interface RelayMessage {
	id: string;
	topic_id: string;
	version: number;
	ciphertext: string;
	created_at_ms: number;
	priority: number;
	/** When its time to live runs out, by the server's clock; absent from a server older than the field. */
	expires_at_ms?: number;
}

/**
 * What a post to a webhook URL is answered with (docs/PROTOCOL.md §3): the stored message's id and when it runs out, by the server's
 * clock. Nothing else of the stored message.
 */
export interface WebhookReceipt {
	id: string;
	expires_at_ms: number;
}

/** A message with its place among the account's changes (docs/PROTOCOL.md §3, Sync): what the sync and history routes send. */
export interface NumberedMessage extends RelayMessage {
	seq: number;
}

/** Which of an account's stored messages a history page holds (docs/PROTOCOL.md §3, History). */
export interface HistoryQuery {
	/** Only messages numbered below this; the newest when null. */
	before: number | null;
	limit: number;
	/** One topic's messages, or every topic's. */
	topic: string | null;
	/** That priority and above; `1` is every message. */
	minPriority: number;
}

/** One page of history: newest first, whether older ones are left, and the account's cursor when it was read. */
export interface HistoryPage {
	messages: NumberedMessage[];
	cursor: number;
	more: boolean;
}

/**
 * A refusal, by its stable `code` (the Errors table in docs/PROTOCOL.md): callers decide on `code` and `status`, never on
 * `message`. Two codes are the client's own and never come from a server: `unreachable` (status 0: no answer at all) and
 * `bad_response` (an answer that isn't the JSON the route promises).
 */
export class ApiError extends Error {
	override readonly name = 'ApiError';

	constructor(
		readonly status: number,
		readonly code: string,
		message: string,
		/** Seconds from `Retry-After`, on a `429`. */
		readonly retryAfterSeconds: number | null = null,
		/** `X-Request-Id`, which a `500`'s log line carries too. */
		readonly requestId: string | null = null,
		options?: ErrorOptions,
		/** The cap a `*_limit` refusal reached, when the server named it. */
		readonly limit: number | null = null
	) {
		super(message, options);
	}
}

export type Fetch = (input: string, init?: RequestInit) => Promise<Response>;

export class ApiClient {
	/**
	 * [fetcher] defaults to the browser's own (a test passes a fake server); [base] is empty for the origin the app was served from,
	 * which is how whsp-server serves it and how the dev server proxies `/v1`. Every answer's `Date` tells [clock] the server's time.
	 */
	/**
	 * Told of every `426 update_required` (docs/PROTOCOL.md, Errors): this page is older than the server wants. The app reloads,
	 * since the server always serves the current web; the refusal is thrown as well.
	 */
	onUpdateRequired: (() => void) | null = null;

	constructor(
		private readonly fetcher: Fetch = (input, init) => fetch(input, init),
		private readonly base = '',
		private readonly clock: ServerClock | null = null
	) {}

	async config(): Promise<ServerConfig> {
		return this.call('GET', '/v1/config', null, null, (o) => ({
			version: num(o, 'version'),
			allow_signup: bool(o, 'allow_signup'),
			turnstile_site_key: nullableStr(o, 'turnstile_site_key'),
			web_push_key: nullableStr(o, 'web_push_key'),
			max_topic_count: numOr(o, 'max_topic_count', WhspProtocol.MAX_TOPICS_PER_ACCOUNT),
			max_device_count: nullableNum(o, 'max_device_count'),
			max_daily_message_count: nullableNum(o, 'max_daily_message_count'),
			max_ttl_seconds: numOr(o, 'max_ttl_seconds', WhspProtocol.MAX_TTL_SECONDS),
			min_versions: minVersions(o.min_versions),
			upgrade_monthly_url: nullableStr(o, 'upgrade_monthly_url'),
			upgrade_yearly_url: nullableStr(o, 'upgrade_yearly_url')
		}));
	}

	/** The account's plan and its caps (docs/PROTOCOL.md §6, Plans). */
	async account(token: string): Promise<AccountStatus> {
		return this.call('GET', '/v1/account', null, token, (o) => ({
			account_id: str(o, 'account_id'),
			email: str(o, 'email'),
			plan: str(o, 'plan') === 'pro' ? 'pro' : 'free',
			plan_ends_at_ms: nullableNum(o, 'plan_ends_at_ms'),
			renews: bool(o, 'renews'),
			plan_granted: bool(o, 'plan_granted'),
			max_topic_count: num(o, 'max_topic_count'),
			max_device_count: nullableNum(o, 'max_device_count'),
			max_daily_message_count: nullableNum(o, 'max_daily_message_count'),
			max_ttl_seconds: num(o, 'max_ttl_seconds'),
			topic_count: num(o, 'topic_count'),
			today_message_count: num(o, 'today_message_count'),
			admin: bool(o, 'admin')
		}));
	}

	/** Every account with its plan and message counts, for the admin only; anyone else gets `404 not_found`. */
	async adminAccounts(token: string): Promise<AdminAccountList> {
		return this.call('GET', '/v1/admin/accounts', null, token, (o) => {
			if (!Array.isArray(o.accounts) || !Array.isArray(o.unmatched_payments))
				throw new Malformed('expected arrays of accounts');
			const t = obj(o.totals);
			return {
				accounts: o.accounts.map((a) => adminAccount(obj(a))),
				totals: {
					account_count: num(t, 'account_count'),
					pro_account_count: num(t, 'pro_account_count'),
					monthly_count: num(t, 'monthly_count'),
					yearly_count: num(t, 'yearly_count'),
					topic_count: num(t, 'topic_count'),
					device_count: num(t, 'device_count'),
					day_message_count: num(t, 'day_message_count'),
					week_message_count: num(t, 'week_message_count'),
					month_message_count: num(t, 'month_message_count')
				},
				unmatched_payments: o.unmatched_payments.map((p) => {
					const payment = obj(p);
					return {
						id: str(payment, 'id'),
						customer_id: nullableStr(payment, 'customer_id'),
						amount_cents: nullableNum(payment, 'amount_cents'),
						currency: nullableStr(payment, 'currency'),
						paid_at_ms: num(payment, 'paid_at_ms'),
						account_deleted: payment.account_deleted === undefined ? false : bool(payment, 'account_deleted')
					};
				}),
				live_deleted_subscriptions: liveDeletedSubscriptions(o.live_deleted_subscriptions)
			};
		});
	}

	async signup(request: SignupRequest): Promise<AuthSession> {
		return this.call('POST', '/v1/auth/signup', request, null, authSession);
	}

	async login(email: string, authKey: string): Promise<AuthSession> {
		return this.call('POST', '/v1/auth/login', { email, auth_key: authKey }, null, authSession);
	}

	async logout(token: string): Promise<void> {
		await this.call('POST', '/v1/auth/logout', null, token, () => undefined);
	}

	/**
	 * `DELETE /v1/account`: deletes the account and everything the server holds for it, once [authKey] (derived from the password
	 * again) proves it's the person's; `401 invalid_credentials` when it isn't, which leaves the session as it was.
	 */
	async deleteAccount(token: string, authKey: string): Promise<void> {
		await this.request('DELETE', '/v1/account', { auth_key: authKey }, token);
	}

	async vault(token: string): Promise<EncryptedVaultRecord> {
		return this.call('GET', '/v1/account/vault', null, token, vaultRecord);
	}

	/** Saves the vault if [expectedRevision] is still the server's; otherwise `409 vault_conflict`. */
	async putVault(token: string, expectedRevision: number, encryptedVault: string): Promise<EncryptedVaultRecord> {
		const body = { expected_revision: expectedRevision, encrypted_vault: encryptedVault };
		return this.call('PUT', '/v1/account/vault', body, token, vaultRecord);
	}

	async recoverChallenge(email: string, recoveryAuthKey: string): Promise<RecoveryChallenge> {
		return this.call(
			'POST',
			'/v1/auth/recover/challenge',
			{ email, recovery_auth_key: recoveryAuthKey },
			null,
			(o) => ({
				account_id: str(o, 'account_id'),
				email: str(o, 'email'),
				vault: vaultRecord(obj(o.vault))
			})
		);
	}

	async recoverComplete(request: RecoveryCompleteRequest): Promise<AuthSession> {
		return this.call('POST', '/v1/auth/recover/complete', request, null, authSession);
	}

	async lookupPairing(token: string, userCode: string): Promise<PairingLookup> {
		const path = `/v1/auth/device/lookup?code=${encodeURIComponent(userCode)}`;
		return this.call('GET', path, null, token, (o) => ({
			pairing_id: str(o, 'pairing_id'),
			user_code: str(o, 'user_code'),
			device_name: str(o, 'device_name'),
			cli_public_key: str(o, 'cli_public_key'),
			expires_at_ms: num(o, 'expires_at_ms'),
			status: str(o, 'status')
		}));
	}

	/** Once per pairing: `409 pairing_taken` after. */
	async mintCliToken(token: string, userCode: string): Promise<MintedCliToken> {
		return this.call('POST', '/v1/auth/device/mint-token', { user_code: userCode }, token, (o) => ({
			cli_session_token: str(o, 'cli_session_token'),
			cli_public_key: str(o, 'cli_public_key'),
			pairing_id: str(o, 'pairing_id')
		}));
	}

	async approvePairing(token: string, userCode: string, sealedBundle: string): Promise<void> {
		const body = { user_code: userCode, sealed_bundle: sealedBundle };
		await this.request('POST', '/v1/auth/device/approve', body, token);
	}

	/**
	 * Registers [topicId] to the account (docs/PROTOCOL.md §4): the relay carries nothing for a topic no account holds. Registering
	 * one the account already holds succeeds too, so a retry is safe.
	 */
	async registerTopic(token: string, topicId: string): Promise<void> {
		await this.request('PUT', `/v1/account/topics/${encodeURIComponent(topicId)}`, null, token);
	}

	/**
	 * Registers [topicId] as a webhook topic (docs/PROTOCOL.md §4), with the public key the server seals its messages with and
	 * [webhookToken], which this client made and saved in the vault at [vaultRevision] first: true when new. The account holding it
	 * already with that token is fine, so a retry is safe. `409 webhook_token_differs` when it holds it with another token,
	 * `409 vault_conflict` when the vault has moved past [vaultRevision], `409 wrong_topic_kind` when it holds it as a sealed topic.
	 */
	async registerWebhookTopic(
		token: string,
		topicId: string,
		publicKey: string,
		webhookToken: string,
		vaultRevision: number
	): Promise<boolean> {
		const body = { kind: 'webhook', public_key: publicKey, webhook_token: webhookToken, vault_revision: vaultRevision };
		const response = await this.request('PUT', `/v1/account/topics/${encodeURIComponent(topicId)}`, body, token);
		return response.status === 201;
	}

	/**
	 * Makes [webhookToken], saved in the vault at [vaultRevision] first, webhook topic [topicId]'s; the old one stops at once
	 * (docs/PROTOCOL.md §4). Sending the token it has already succeeds too, so a retry is safe. `409 vault_conflict` when the vault
	 * has moved past [vaultRevision].
	 */
	async setWebhookToken(token: string, topicId: string, webhookToken: string, vaultRevision: number): Promise<void> {
		const path = `/v1/account/topics/${encodeURIComponent(topicId)}/webhook-token`;
		await this.request('POST', path, { webhook_token: webhookToken, vault_revision: vaultRevision }, token);
	}

	/** The topics the account registered, oldest first, with each webhook topic's token hash (docs/PROTOCOL.md §4). */
	async topics(token: string): Promise<AccountTopic[]> {
		return this.call('GET', '/v1/account/topics', null, token, (o) => {
			if (!Array.isArray(o.topics)) throw new Malformed('expected an array for topics');
			return o.topics.map((t) => accountTopic(obj(t)));
		});
	}

	/** Unregisters [topicId], deleting its stored messages; `404 unknown_topic` when the account doesn't hold it. */
	async unregisterTopic(token: string, topicId: string): Promise<void> {
		await this.request('DELETE', `/v1/account/topics/${encodeURIComponent(topicId)}`, null, token);
	}

	/**
	 * Registers this browser for web push to the session's account, or again with what it says now (docs/PROTOCOL.md §4, Devices):
	 * true when it's new. The device goes when the session does.
	 */
	async registerDevice(token: string, deviceId: string, device: BrowserDevice): Promise<boolean> {
		const response = await this.request('PUT', `/v1/account/devices/${encodeURIComponent(deviceId)}`, device, token);
		return response.status === 201;
	}

	/** The account's devices and browsers getting push, with its cap (docs/PROTOCOL.md §4, Devices). Never a push token or key. */
	async devices(token: string): Promise<AccountDeviceList> {
		return this.call('GET', '/v1/account/devices', null, token, (o) => {
			if (!Array.isArray(o.devices)) throw new Malformed('expected an array for devices');
			return {
				devices: o.devices.map((d) => accountDevice(obj(d))),
				max_device_count: nullableNum(o, 'max_device_count')
			};
		});
	}

	/**
	 * Removes a device of the account; false when the account didn't have it (already gone, say with an earlier session). This
	 * browser's own is only unregistered; another one is also signed out.
	 */
	async removeDevice(token: string, deviceId: string): Promise<boolean> {
		try {
			await this.request('DELETE', `/v1/account/devices/${encodeURIComponent(deviceId)}`, null, token);
			return true;
		} catch (error) {
			if (error instanceof ApiError && error.status === 404) return false;
			throw error;
		}
	}

	/** Publishes a sealed message; anyone with a topic's publish key may, so no token. The relay answers with what it stored. */
	async publish(topicId: string, envelope: PublishEnvelope): Promise<RelayMessage> {
		return this.call('POST', `/v1/topics/${encodeURIComponent(topicId)}`, envelope, null, relayMessage);
	}

	/**
	 * Posts [message] to a webhook topic's URL, as any app would (docs/PROTOCOL.md §3): no session, the token is the permission. The
	 * server seals it as it arrives and answers with the stored message's id and when it runs out.
	 */
	async publishWebhook(webhookToken: string, message: WebhookMessage): Promise<WebhookReceipt> {
		return this.call('POST', webhookPath(webhookToken), message, null, webhookReceipt);
	}

	/**
	 * Deletes a stored message from a topic the account holds; `404 not_found` when the relay no longer has it. Every open connection
	 * following the topic hears of it as a `removed` event, this one included.
	 */
	async deleteMessage(token: string, topicId: string, messageId: string): Promise<void> {
		const path = `/v1/topics/${encodeURIComponent(topicId)}/messages/${encodeURIComponent(messageId)}`;
		await this.request('DELETE', path, null, token);
	}

	/** A page of the account's stored messages, newest first (docs/PROTOCOL.md §3, History). */
	async history(token: string, query: HistoryQuery): Promise<HistoryPage> {
		const params = new URLSearchParams({ limit: String(query.limit) });
		if (query.before !== null) params.set('before', String(query.before));
		if (query.topic !== null) params.set('topic', query.topic);
		if (query.minPriority > 1) params.set('min_priority', String(query.minPriority));
		return this.call('GET', `/v1/account/messages?${params.toString()}`, null, token, (o) => {
			if (!Array.isArray(o.messages)) throw new Malformed('expected an array for messages');
			return {
				messages: o.messages.map((m) => numberedMessage(obj(m))),
				cursor: num(o, 'cursor'),
				more: bool(o, 'more')
			};
		});
	}

	private async call<T>(
		method: string,
		path: string,
		body: unknown,
		token: string | null,
		decode: (o: Json) => T
	): Promise<T> {
		const response = await this.request(method, path, body, token);
		if (response.status === 204) return decode({});
		try {
			return decode(obj(await response.json()));
		} catch (cause) {
			const requestId = response.headers.get('x-request-id');
			throw new ApiError(response.status, 'bad_response', 'The server sent an unexpected answer', null, requestId, {
				cause
			});
		}
	}

	/** Sends a request and gives the answer when it is a success, whatever its body; a refusal becomes an [ApiError]. */
	private async request(method: string, path: string, body: unknown, token: string | null): Promise<Response> {
		const headers: Record<string, string> = { accept: 'application/json', 'whsp-client': WHSP_CLIENT };
		if (body !== null) headers['content-type'] = 'application/json';
		if (token !== null) headers.authorization = `Bearer ${token}`;
		let response: Response;
		try {
			response = await this.fetcher(this.base + path, {
				method,
				headers,
				body: body === null ? undefined : JSON.stringify(body),
				cache: 'no-store'
			});
		} catch (cause) {
			throw new ApiError(0, 'unreachable', 'The server could not be reached', null, null, { cause });
		}
		this.clock?.heard(response.headers.get('date'));
		if (!response.ok) {
			const refused = await refusal(response, response.headers.get('x-request-id'));
			if (refused.code === 'update_required') this.onUpdateRequired?.();
			throw refused;
		}
		return response;
	}
}

/** The path of a webhook topic's URL, from the server's root. */
export function webhookPath(webhookToken: string): string {
	return `/v1/hook/${encodeURIComponent(webhookToken)}`;
}

/** The refusal [response] carries, or one made from its status when the body isn't `{error, message}`. */
async function refusal(response: Response, requestId: string | null): Promise<ApiError> {
	const retryAfter = Number(response.headers.get('retry-after') ?? Number.NaN);
	const retryAfterSeconds = Number.isFinite(retryAfter) && retryAfter >= 0 ? retryAfter : null;
	try {
		const o = obj(await response.json());
		const limit = typeof o.limit === 'number' && Number.isSafeInteger(o.limit) ? o.limit : null;
		return new ApiError(
			response.status,
			str(o, 'error'),
			str(o, 'message'),
			retryAfterSeconds,
			requestId,
			undefined,
			limit
		);
	} catch {
		return new ApiError(response.status, 'bad_response', `HTTP ${response.status}`, retryAfterSeconds, requestId);
	}
}

// ---- Decoding: the fields a route promises, with their types, or `bad_response` ----

export type Json = Record<string, unknown>;

class Malformed extends Error {}

export function obj(value: unknown): Json {
	if (typeof value !== 'object' || value === null || Array.isArray(value)) throw new Malformed('expected an object');
	return value as Json;
}

export function str(o: Json, key: string): string {
	const value = o[key];
	if (typeof value !== 'string') throw new Malformed(`expected a string for ${key}`);
	return value;
}

function nullableStr(o: Json, key: string): string | null {
	const value = o[key];
	return value === null || value === undefined ? null : str(o, key);
}

function num(o: Json, key: string): number {
	const value = o[key];
	if (typeof value !== 'number' || !Number.isSafeInteger(value)) throw new Malformed(`expected an integer for ${key}`);
	return value;
}

/** [key]'s whole number, or [fallback] when an older server leaves it out. */
function numOr(o: Json, key: string, fallback: number): number {
	return o[key] === undefined ? fallback : num(o, key);
}

/** [key]'s whole number, or null when it's null or left out. */
function nullableNum(o: Json, key: string): number | null {
	return o[key] === null || o[key] === undefined ? null : num(o, key);
}

function bool(o: Json, key: string): boolean {
	const value = o[key];
	if (typeof value !== 'boolean') throw new Malformed(`expected a boolean for ${key}`);
	return value;
}

/** `live_deleted_subscriptions`, or none from a server that leaves it out. */
function liveDeletedSubscriptions(value: unknown): AdminSubscription[] {
	if (value === undefined) return [];
	if (!Array.isArray(value)) throw new Malformed('expected an array of subscriptions');
	return value.map((s) => {
		const subscription = obj(s);
		return { id: str(subscription, 'id'), customer_id: nullableStr(subscription, 'customer_id') };
	});
}

function minVersions(value: unknown): MinVersions {
	if (value === undefined || value === null) return { android: null, ios: null, cli: null, bridge: null };
	const o = obj(value);
	return {
		android: nullableStr(o, 'android'),
		ios: nullableStr(o, 'ios'),
		cli: nullableStr(o, 'cli'),
		bridge: nullableStr(o, 'bridge')
	};
}

function accountTopic(o: Json): AccountTopic {
	const kind = str(o, 'kind');
	const disabled = o.disabled === true;
	if (kind !== 'webhook') return { topic_id: str(o, 'topic_id'), kind: 'sealed', disabled };
	return { topic_id: str(o, 'topic_id'), kind, webhook_token_hash: str(o, 'webhook_token_hash'), disabled };
}

function adminAccount(o: Json): AdminAccount {
	const interval = nullableStr(o, 'interval');
	return {
		id: str(o, 'id'),
		email: str(o, 'email'),
		created_at_ms: num(o, 'created_at_ms'),
		last_active_at_ms: nullableNum(o, 'last_active_at_ms'),
		plan: str(o, 'plan') === 'pro' ? 'pro' : 'free',
		interval: interval === 'month' || interval === 'year' ? interval : null,
		plan_ends_at_ms: nullableNum(o, 'plan_ends_at_ms'),
		renews: bool(o, 'renews'),
		plan_granted: bool(o, 'plan_granted'),
		stripe_customer_id: nullableStr(o, 'stripe_customer_id'),
		topic_count: num(o, 'topic_count'),
		device_count: num(o, 'device_count'),
		day_message_count: num(o, 'day_message_count'),
		week_message_count: num(o, 'week_message_count'),
		month_message_count: num(o, 'month_message_count')
	};
}

function accountDevice(o: Json): AccountDevice {
	return {
		id: str(o, 'id'),
		platform: str(o, 'platform'),
		sealed_name: nullableStr(o, 'sealed_name'),
		created_at_ms: num(o, 'created_at_ms'),
		registered_at_ms: num(o, 'registered_at_ms'),
		expires_at_ms: num(o, 'expires_at_ms')
	};
}

function vaultRecord(o: Json): EncryptedVaultRecord {
	return {
		revision: num(o, 'revision'),
		encrypted_vault: str(o, 'encrypted_vault'),
		password_wrapped_key: str(o, 'password_wrapped_key'),
		recovery_wrapped_key: str(o, 'recovery_wrapped_key'),
		updated_at_ms: num(o, 'updated_at_ms')
	};
}

/** A relay message, from an HTTP answer or a `message` event (docs/PROTOCOL.md §3). */
export function relayMessage(o: Json): RelayMessage {
	const message: RelayMessage = {
		id: str(o, 'id'),
		topic_id: str(o, 'topic_id'),
		version: num(o, 'version'),
		ciphertext: str(o, 'ciphertext'),
		created_at_ms: num(o, 'created_at_ms'),
		priority: num(o, 'priority')
	};
	if (o.expires_at_ms !== undefined && o.expires_at_ms !== null) message.expires_at_ms = num(o, 'expires_at_ms');
	return message;
}

export function webhookReceipt(o: Json): WebhookReceipt {
	return { id: str(o, 'id'), expires_at_ms: num(o, 'expires_at_ms') };
}

/** A relay message with its `seq`, from a history page or an event on a connection following the account. */
export function numberedMessage(o: Json): NumberedMessage {
	return { ...relayMessage(o), seq: seq(o, 'seq') };
}

/** A whole number from `0`: a `seq` or a cursor. */
export function seq(o: Json, key: string): number {
	const value = num(o, key);
	if (value < 0) throw new Malformed(`expected a whole number for ${key}`);
	return value;
}

function authSession(o: Json): AuthSession {
	return {
		account_id: str(o, 'account_id'),
		email: str(o, 'email'),
		token: str(o, 'token'),
		vault: vaultRecord(obj(o.vault))
	};
}
