import type { EncryptedVaultRecord, Fetch } from '$lib/api/client';

// The account and vault routes of whsp-server, in memory, behind a `fetch`: enough of the real rules (revisions, conflicts, revoked
// tokens, rotated keys) for the session's tests to run against it through the real ApiClient. It compares keys as sent; the real
// server's hashing is its own business and has its own tests.

interface Account {
	id: string;
	email: string;
	authKey: string;
	recoveryAuthKey: string;
	vault: EncryptedVaultRecord;
	createdAtMs: number;
}

export class FakeWhspServer {
	readonly accounts = new Map<string, Account>();
	readonly tokens = new Map<string, string>();
	allowSignup = true;
	turnstileSiteKey: string | null = null;
	/** The next this many vault saves each lose a race: another device saves first. */
	interferingSaves = 0;
	/** Every request, as `METHOD /path`. */
	readonly calls: string[] = [];
	#next = 1;
	#now = 1_700_000_000_000;

	readonly fetch: Fetch = async (input, init) => {
		const method = init?.method ?? 'GET';
		const path = new URL(input, 'http://whsp.test').pathname;
		this.calls.push(`${method} ${path}`);
		const body = typeof init?.body === 'string' ? (JSON.parse(init.body) as Record<string, unknown>) : {};
		const headers = new Headers(init?.headers);
		const token = headers.get('authorization')?.replace(/^Bearer /, '') ?? null;
		return Promise.resolve(this.#route(`${method} ${path}`, body, token));
	};

	/** Ends every session of [email], as a recovery on another device does. */
	revokeSessions(email: string): void {
		const account = this.accounts.get(email);
		for (const [token, id] of this.tokens) if (id === account?.id) this.tokens.delete(token);
	}

	#route(route: string, body: Record<string, unknown>, token: string | null): Response {
		switch (route) {
			case 'GET /v1/config':
				return json(200, { version: 1, allow_signup: this.allowSignup, turnstile_site_key: this.turnstileSiteKey });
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
