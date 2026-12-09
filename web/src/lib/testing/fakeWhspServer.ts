import type { EncryptedVaultRecord, Fetch, RelayMessage } from '$lib/api/client';
import { isValidWebhookToken, normalizeUserCode, webhookTokenHash } from '$lib/crypto';

// The account, vault, topic and pairing routes of whsp-server, and publishing, in memory, behind a `fetch`: enough of the real
// rules (revisions, conflicts, revoked tokens, rotated keys, registered topics) for the session's tests to run against it through
// the real ApiClient. It compares keys as sent; the real server's hashing is its own business and has its own tests.

interface Account {
	id: string;
	email: string;
	authKey: string;
	recoveryAuthKey: string;
	vault: EncryptedVaultRecord;
	createdAtMs: number;
}

interface Device {
	id: string;
	accountId: string;
	token: string;
	platform: string;
	body: Record<string, unknown>;
	createdAtMs: number;
	registeredAtMs: number;
}

interface Pairing {
	id: string;
	code: string;
	cliPublicKey: string;
	deviceName: string;
	status: 'pending' | 'approving' | 'approved';
	accountId: string | null;
	cliToken: string | null;
	sealedBundle: string | null;
}

export class FakeWhspServer {
	readonly accounts = new Map<string, Account>();
	readonly tokens = new Map<string, string>();
	/** Registered topic ids, each with the account that holds it. */
	readonly topics = new Map<string, string>();
	/** Webhook topics' current tokens, by topic id; a topic not here is sealed. The real server keeps only each token's hash. */
	readonly webhooks = new Map<string, string>();
	/** `min_versions`: each platform's minimum, none unless a test sets one, as a server whose owner set none. */
	minVersions: Record<'android' | 'ios' | 'cli' | 'bridge', string | null> = {
		android: null,
		ios: null,
		cli: null,
		bridge: null
	};
	topicLimit = 100;
	/** `max_device_count`: null is no cap. */
	deviceLimit: number | null = 20;
	/** Registered devices by id, each with the body it last sent. */
	readonly devices = new Map<string, Device>();
	/** Live pairings by user code. */
	readonly pairings = new Map<string, Pairing>();
	allowSignup = true;
	turnstileSiteKey: string | null = null;
	/** The next this many vault saves each lose a race: another device saves first. */
	interferingSaves = 0;
	/** The next this many webhook registrations and token sets fail before the server takes them, as a dropped connection would. */
	failingTokenSets = 0;
	/** The next this many webhook registrations and token sets are refused with `426 update_required`: a client too old for them. */
	outdatedTokenSets = 0;
	/** Runs once, before the next webhook registration or token set is answered: another device acting in between. */
	beforeTokenSet: (() => Promise<void>) | null = null;
	/** Stored messages by id, as the relay keeps them. */
	readonly messages = new Map<string, RelayMessage>();
	/** Every publish body, as sent. */
	readonly published: Record<string, unknown>[] = [];
	/** Every request, as `METHOD /path`. */
	readonly calls: string[] = [];
	#next = 1;
	#now = 1_700_000_000_000;

	readonly fetch: Fetch = async (input, init) => {
		const method = init?.method ?? 'GET';
		const url = new URL(input, 'http://whsp.test');
		const path = url.pathname;
		this.calls.push(`${method} ${path}`);
		const body = typeof init?.body === 'string' ? (JSON.parse(init.body) as Record<string, unknown>) : {};
		const headers = new Headers(init?.headers);
		const token = headers.get('authorization')?.replace(/^Bearer /, '') ?? null;
		if (`${method} ${path}` === 'GET /v1/account/topics') return this.#accountTopics(token);
		const between = this.beforeTokenSet;
		if (between !== null && (body.kind === 'webhook' || path.endsWith('/webhook-token'))) {
			this.beforeTokenSet = null;
			await between();
		}
		return Promise.resolve(this.#route(`${method} ${path}`, body, token, url.searchParams));
	};

	/** What `whsp login` does first: a pairing for [cliPublicKey], as `POST /v1/auth/device/start` makes it. */
	startPairing(cliPublicKey: string, deviceName = 'whsp-cli'): { pairing_id: string; user_code: string } {
		const n = this.#next++;
		const code = `TEST-${String(n).padStart(4, '0')}`;
		const pairing: Pairing = {
			id: `pair_${n}`,
			code,
			cliPublicKey,
			deviceName,
			status: 'pending',
			accountId: null,
			cliToken: null,
			sealedBundle: null
		};
		this.pairings.set(code, pairing);
		return { pairing_id: pairing.id, user_code: code };
	}

	/** Ten minutes pass: the pairing goes, and a CLI token minted for it but never collected is revoked. */
	expirePairing(code: string): void {
		const pairing = this.pairings.get(code);
		const token = pairing?.status === 'approved' ? null : pairing?.cliToken;
		if (token != null) this.tokens.delete(token);
		this.pairings.delete(code);
	}

	/** Ends every session of [email], as a recovery on another device does. */
	revokeSessions(email: string): void {
		const account = this.accounts.get(email);
		for (const [token, id] of this.tokens) if (id === account?.id) this.tokens.delete(token);
	}

	#route(route: string, body: Record<string, unknown>, token: string | null, query: URLSearchParams): Response {
		const topic = /^(PUT|DELETE) \/v1\/account\/topics\/([^/]+)$/.exec(route);
		if (topic !== null) return this.#topic(topic[1] === 'PUT', decodeURIComponent(topic[2] ?? ''), body, token);
		const setToken = /^POST \/v1\/account\/topics\/([^/]+)\/webhook-token$/.exec(route);
		if (setToken !== null) return this.#setWebhookToken(decodeURIComponent(setToken[1] ?? ''), body, token);
		const hook = /^POST \/v1\/hook\/([^/]+)$/.exec(route);
		if (hook !== null) {
			// The real server seals the body with the topic's public key; this one only records it.
			const hookToken = decodeURIComponent(hook[1] ?? '');
			const topicId = [...this.webhooks].find(([, t]) => t === hookToken)?.[0];
			if (topicId === undefined) return refuse(404, 'unknown_topic', 'No such webhook');
			if (typeof body.title !== 'string' && typeof body.body !== 'string')
				return refuse(400, 'bad_payload', 'A message needs a title or a body');
			return this.#store(topicId, body, 'sealed-by-the-server', true);
		}
		const publish = /^POST \/v1\/topics\/([^/]+)$/.exec(route);
		if (publish !== null) {
			const topicId = decodeURIComponent(publish[1] ?? '');
			if (!this.topics.has(topicId)) return refuse(404, 'unknown_topic', 'No account holds this topic');
			if (this.webhooks.has(topicId)) return refuse(409, 'wrong_topic_kind', 'This topic takes webhooks');
			return this.#store(topicId, body, text(body.ciphertext));
		}
		const remove = /^DELETE \/v1\/topics\/([^/]+)\/messages\/([^/]+)$/.exec(route);
		if (remove !== null) {
			const account = this.#authed(token);
			if (account === undefined) return refuse(401, 'invalid_token', 'No session');
			const topicId = decodeURIComponent(remove[1] ?? '');
			if (this.topics.get(topicId) !== account.id)
				return refuse(404, 'unknown_topic', 'This account does not hold this topic');
			const id = decodeURIComponent(remove[2] ?? '');
			if (this.messages.get(id)?.topic_id !== topicId) return refuse(404, 'not_found', 'Message not found');
			this.messages.delete(id);
			return new Response(null, { status: 204 });
		}
		const device = /^(PUT|DELETE) \/v1\/account\/devices\/([^/]+)$/.exec(route);
		if (device !== null) return this.#device(device[1] ?? '', decodeURIComponent(device[2] ?? ''), body, token);
		switch (route) {
			case 'GET /v1/account/devices':
				return this.#listDevices(token);
			case 'POST /v1/auth/device/start':
				return json(201, { ...this.startPairing(text(body.cli_public_key), text(body.device_name)), expires_at_ms: 0 });
			case 'GET /v1/auth/device/lookup':
				return this.#lookupPairing(query.get('code') ?? '', token);
			case 'POST /v1/auth/device/mint-token':
				return this.#mintCliToken(body, token);
			case 'POST /v1/auth/device/approve':
				return this.#approvePairing(body, token);
			case 'GET /v1/auth/device/poll':
				return this.#pollPairing(query);
			case 'GET /v1/config':
				return json(200, {
					version: 1,
					allow_signup: this.allowSignup,
					turnstile_site_key: this.turnstileSiteKey,
					max_topic_count: this.topicLimit,
					max_device_count: this.deviceLimit,
					min_versions: this.minVersions
				});
			case 'POST /v1/auth/signup':
				return this.#signup(body);
			case 'POST /v1/auth/login': {
				const account = this.accounts.get(text(body.email));
				if (account?.authKey !== text(body.auth_key))
					return refuse(401, 'invalid_credentials', 'Invalid email or password');
				return this.#session(account);
			}
			case 'POST /v1/auth/logout':
				if (token === null || !this.tokens.delete(token))
					return refuse(401, 'invalid_token', 'Missing or invalid token');
				return new Response(null, { status: 204 });
			case 'DELETE /v1/account':
				return this.#deleteAccount(body, token);
			case 'GET /v1/account/vault': {
				const account = this.#authed(token);
				return account === undefined ? refuse(401, 'invalid_token', 'No session') : json(200, account.vault);
			}
			case 'PUT /v1/account/vault':
				return this.#putVault(body, token);
			case 'POST /v1/auth/recover/challenge': {
				const account = this.#recovering(body);
				if (account === undefined) return refuse(401, 'invalid_recovery_key', 'Invalid email or recovery key');
				return json(200, { account_id: account.id, email: account.email, vault: account.vault });
			}
			case 'POST /v1/auth/recover/complete':
				return this.#recoverComplete(body);
			default:
				return refuse(404, 'not_found', 'Not found');
		}
	}

	/** Adds a device of [accountId]'s, as another phone or browser registering would. */
	addDevice(accountId: string, id: string, platform: string, sealedName: string | null, registeredAtMs: number): void {
		const body = sealedName === null ? {} : { sealed_name: sealedName };
		const token = `tok_other_${this.#next++}`;
		this.tokens.set(token, accountId);
		this.devices.set(id, { id, accountId, token, platform, body, createdAtMs: registeredAtMs, registeredAtMs });
	}

	#device(method: string, id: string, body: Record<string, unknown>, token: string | null): Response {
		const account = this.#authed(token);
		if (account === undefined || token === null) return refuse(401, 'invalid_token', 'No session');
		const existing = this.devices.get(id);
		if (method === 'DELETE') {
			if (existing?.accountId !== account.id) return refuse(404, 'not_found', 'This account has no such device');
			this.devices.delete(id);
			// Removing another device signs it out (docs/PROTOCOL.md §4, Devices).
			if (existing.token !== token) this.tokens.delete(existing.token);
			return new Response(null, { status: 204 });
		}
		const held = [...this.devices.values()].filter((d) => d.accountId === account.id).length;
		if (existing === undefined && this.deviceLimit !== null && held >= this.deviceLimit)
			return json(403, { error: 'device_limit', message: 'Too many devices', limit: this.deviceLimit });
		const now = this.#tick();
		this.devices.set(id, {
			id,
			accountId: account.id,
			token,
			platform: text(body.platform),
			body,
			createdAtMs: existing?.createdAtMs ?? now,
			registeredAtMs: now
		});
		return new Response(null, { status: existing === undefined ? 201 : 204 });
	}

	#listDevices(token: string | null): Response {
		const account = this.#authed(token);
		if (account === undefined) return refuse(401, 'invalid_token', 'No session');
		const devices = [...this.devices.values()]
			.filter((d) => d.accountId === account.id)
			.sort((a, b) => b.registeredAtMs - a.registeredAtMs)
			.map((d) => ({
				id: d.id,
				platform: d.platform,
				sealed_name: typeof d.body.sealed_name === 'string' ? d.body.sealed_name : null,
				created_at_ms: d.createdAtMs,
				registered_at_ms: d.registeredAtMs,
				expires_at_ms: d.registeredAtMs + 60 * 86_400_000
			}));
		return json(200, { devices, max_device_count: this.deviceLimit });
	}

	#signup(body: Record<string, unknown>): Response {
		if (!this.allowSignup) return refuse(403, 'signup_closed', 'Sign-up is disabled');
		if (this.turnstileSiteKey !== null && body.turnstile_token !== 'passed')
			return refuse(403, 'captcha_failed', 'Human check failed');
		const email = text(body.email);
		if (this.accounts.has(email)) return refuse(409, 'email_taken', 'An account with this email already exists');
		const now = this.#tick();
		const account: Account = {
			id: `acct_${this.#next++}`,
			email,
			authKey: text(body.auth_key),
			recoveryAuthKey: text(body.recovery_auth_key),
			vault: {
				revision: 1,
				encrypted_vault: text(body.encrypted_vault),
				password_wrapped_key: text(body.password_wrapped_key),
				recovery_wrapped_key: text(body.recovery_wrapped_key),
				updated_at_ms: now
			},
			createdAtMs: now
		};
		this.accounts.set(email, account);
		return this.#session(account);
	}

	#deleteAccount(body: Record<string, unknown>, token: string | null): Response {
		const account = this.#authed(token);
		if (account === undefined) return refuse(401, 'invalid_token', 'No session');
		if (account.authKey !== text(body.auth_key)) return refuse(401, 'invalid_credentials', 'Wrong password');
		this.accounts.delete(account.email);
		for (const [t, id] of this.tokens) if (id === account.id) this.tokens.delete(t);
		for (const [topicId, id] of this.topics) {
			if (id !== account.id) continue;
			this.topics.delete(topicId);
			for (const [messageId, message] of this.messages)
				if (message.topic_id === topicId) this.messages.delete(messageId);
		}
		return new Response(null, { status: 204 });
	}

	/** A message as the relay stores it, after the checks every publish route shares. */
	/** Stores a message; [receipt], for a webhook post, answers as the real server does there: only its id and when it runs out. */
	#store(topicId: string, body: Record<string, unknown>, ciphertext: string, receipt = false): Response {
		const ttl = typeof body.ttl_seconds === 'number' ? body.ttl_seconds : 259_200;
		if (ttl < 3_600) return refuse(400, 'bad_ttl', 'ttl_seconds under an hour');
		const message = {
			id: `msg_${this.#next++}`,
			topic_id: topicId,
			version: 1,
			ciphertext,
			created_at_ms: this.#now++,
			priority: typeof body.priority === 'number' ? body.priority : 3
		};
		this.messages.set(message.id, message);
		this.published.push(body);
		if (receipt) return json(200, { id: message.id, expires_at_ms: message.created_at_ms + ttl * 1000 });
		return json(202, message);
	}

	#topic(register: boolean, topicId: string, body: Record<string, unknown>, token: string | null): Response {
		const account = this.#authed(token);
		if (account === undefined) return refuse(401, 'invalid_token', 'No session');
		const holder = this.topics.get(topicId);
		if (!register) {
			if (holder !== account.id) return refuse(404, 'unknown_topic', 'This account does not hold this topic');
			this.topics.delete(topicId);
			this.webhooks.delete(topicId);
			return new Response(null, { status: 204 });
		}
		const webhook = body.kind === 'webhook';
		if (webhook) {
			const refused = this.#webhookTokenRefusal(account, topicId, body);
			if (refused !== null) return refused;
		}
		const webhookToken = text(body.webhook_token);
		if (holder === account.id) {
			if (webhook !== this.webhooks.has(topicId)) return refuse(409, 'wrong_topic_kind', 'Held as the other kind');
			if (webhook && this.webhooks.get(topicId) !== webhookToken)
				return refuse(409, 'webhook_token_differs', 'Held with another token');
			return new Response(null, { status: 204 });
		}
		if (holder !== undefined) return refuse(409, 'topic_taken', 'Another account holds this topic');
		const held = [...this.topics.values()].filter((id) => id === account.id).length;
		if (held >= this.topicLimit)
			return json(403, { error: 'topic_limit', message: 'Too many topics', limit: this.topicLimit });
		this.topics.set(topicId, account.id);
		if (webhook) this.webhooks.set(topicId, webhookToken);
		return new Response(null, { status: 201 });
	}

	#setWebhookToken(topicId: string, body: Record<string, unknown>, token: string | null): Response {
		const account = this.#authed(token);
		if (account === undefined) return refuse(401, 'invalid_token', 'No session');
		if (this.topics.get(topicId) !== account.id)
			return refuse(404, 'unknown_topic', 'This account does not hold this topic');
		if (!this.webhooks.has(topicId)) return refuse(409, 'wrong_topic_kind', 'A sealed topic has no webhook');
		const refused = this.#webhookTokenRefusal(account, topicId, body);
		if (refused !== null) return refused;
		this.webhooks.set(topicId, text(body.webhook_token));
		return new Response(null, { status: 204 });
	}

	/** What both webhook token routes refuse before they change anything: a dropped call, a bad token, a stale vault, a taken token. */
	#webhookTokenRefusal(account: Account, topicId: string, body: Record<string, unknown>): Response | null {
		if (this.failingTokenSets > 0) {
			this.failingTokenSets--;
			return refuse(503, 'unavailable', 'The call was dropped');
		}
		if (this.outdatedTokenSets > 0) {
			this.outdatedTokenSets--;
			return refuse(426, 'update_required', 'This client is too old');
		}
		const webhookToken = text(body.webhook_token);
		if (!isValidWebhookToken(webhookToken)) return refuse(400, 'bad_webhook_token', 'Not a webhook token');
		if (typeof body.vault_revision !== 'number') return refuse(400, 'bad_request', 'vault_revision is missing');
		if (body.vault_revision !== account.vault.revision)
			return refuse(409, 'vault_conflict', `Vault changed elsewhere (revision ${account.vault.revision})`);
		for (const [id, held] of this.webhooks)
			if (id !== topicId && held === webhookToken) return refuse(409, 'webhook_token_taken', 'Another topic has it');
		return null;
	}

	/** `GET /v1/account/topics`: the account's topics, oldest first, a webhook topic's with its token's hash. */
	async #accountTopics(token: string | null): Promise<Response> {
		const account = this.#authed(token);
		if (account === undefined) return refuse(401, 'invalid_token', 'No session');
		const topics = await Promise.all(
			[...this.topics]
				.filter(([, holder]) => holder === account.id)
				.map(async ([topicId]) => {
					const held = this.webhooks.get(topicId);
					if (held === undefined) return { topic_id: topicId, kind: 'sealed' };
					return { topic_id: topicId, kind: 'webhook', webhook_token_hash: await webhookTokenHash(held) };
				})
		);
		return json(200, { topics });
	}

	#lookupPairing(code: string, token: string | null): Response {
		if (this.#authed(token) === undefined) return refuse(401, 'invalid_token', 'No session');
		const pairing = this.pairings.get(normalizeUserCode(code));
		if (pairing === undefined) return refuse(404, 'not_found', 'Pairing code not found or expired');
		return json(200, {
			pairing_id: pairing.id,
			user_code: pairing.code,
			device_name: pairing.deviceName,
			cli_public_key: pairing.cliPublicKey,
			expires_at_ms: this.#now + 600_000,
			status: pairing.status
		});
	}

	#mintCliToken(body: Record<string, unknown>, token: string | null): Response {
		const account = this.#authed(token);
		if (account === undefined) return refuse(401, 'invalid_token', 'No session');
		const pairing = this.pairings.get(normalizeUserCode(text(body.user_code)));
		if (pairing === undefined) return refuse(404, 'not_found', 'Pairing code not found or expired');
		if (pairing.status !== 'pending') return refuse(409, 'pairing_taken', 'This pairing was already approved');
		const cliToken = `whsp_tok_fakecli${this.#next++}`;
		this.tokens.set(cliToken, account.id);
		Object.assign(pairing, { status: 'approving', accountId: account.id, cliToken });
		return json(200, { cli_session_token: cliToken, cli_public_key: pairing.cliPublicKey, pairing_id: pairing.id });
	}

	#approvePairing(body: Record<string, unknown>, token: string | null): Response {
		const account = this.#authed(token);
		if (account === undefined) return refuse(401, 'invalid_token', 'No session');
		const pairing = this.pairings.get(normalizeUserCode(text(body.user_code)));
		if (pairing === undefined) return refuse(404, 'not_found', 'Pairing code not found or expired');
		if (pairing.status === 'pending') return refuse(409, 'pairing_not_minted', 'Mint the CLI token first');
		if (pairing.status !== 'approving' || pairing.accountId !== account.id)
			return refuse(409, 'pairing_taken', 'This pairing was already approved');
		Object.assign(pairing, { status: 'approved', sealedBundle: text(body.sealed_bundle) });
		return new Response(null, { status: 204 });
	}

	#pollPairing(query: URLSearchParams): Response {
		const pairing = this.pairings.get(normalizeUserCode(query.get('code') ?? ''));
		if (pairing?.id !== query.get('pairing_id')) return refuse(404, 'not_found', 'Pairing not found or expired');
		if (pairing.status !== 'approved') return json(200, { status: 'pending' });
		this.pairings.delete(pairing.code);
		return json(200, { status: 'approved', sealed_bundle: pairing.sealedBundle });
	}

	#putVault(body: Record<string, unknown>, token: string | null): Response {
		const account = this.#authed(token);
		if (account === undefined) return refuse(401, 'invalid_token', 'No session');
		if (this.interferingSaves > 0) {
			this.interferingSaves--;
			account.vault = { ...account.vault, revision: account.vault.revision + 1, updated_at_ms: this.#tick() };
		}
		if (body.expected_revision !== account.vault.revision)
			return refuse(409, 'vault_conflict', `Vault changed elsewhere (revision ${account.vault.revision})`);
		account.vault = {
			...account.vault,
			revision: account.vault.revision + 1,
			encrypted_vault: text(body.encrypted_vault),
			updated_at_ms: this.#tick()
		};
		return json(200, account.vault);
	}

	#recoverComplete(body: Record<string, unknown>): Response {
		const account = this.#recovering(body);
		if (account === undefined) return refuse(401, 'invalid_recovery_key', 'Invalid email or recovery key');
		account.authKey = text(body.new_auth_key);
		account.recoveryAuthKey = text(body.new_recovery_auth_key);
		account.vault = {
			revision: account.vault.revision + 1,
			encrypted_vault: text(body.encrypted_vault),
			password_wrapped_key: text(body.new_password_wrapped_key),
			recovery_wrapped_key: text(body.new_recovery_wrapped_key),
			updated_at_ms: this.#tick()
		};
		this.revokeSessions(account.email);
		return this.#session(account);
	}

	#recovering(body: Record<string, unknown>): Account | undefined {
		const account = this.accounts.get(text(body.email));
		return account?.recoveryAuthKey === text(body.recovery_auth_key) ? account : undefined;
	}

	#authed(token: string | null): Account | undefined {
		const id = token === null ? undefined : this.tokens.get(token);
		return [...this.accounts.values()].find((a) => a.id === id);
	}

	#session(account: Account): Response {
		const token = `whsp_tok_fake${this.#next++}`;
		this.tokens.set(token, account.id);
		return json(200, { account_id: account.id, email: account.email, token, vault: account.vault });
	}

	#tick(): number {
		return (this.#now += 1000);
	}
}

function text(value: unknown): string {
	return typeof value === 'string' ? value : '';
}

function json(status: number, body: unknown): Response {
	return new Response(JSON.stringify(body), { status, headers: { 'content-type': 'application/json' } });
}

function refuse(status: number, error: string, message: string): Response {
	return json(status, { error, message });
}
