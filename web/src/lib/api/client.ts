// The account and vault routes of docs/PROTOCOL.md §3 and §4, as the browser calls them. Nothing here sees a password or a key
// that opens anything: the requests carry only what the crypto in $lib/crypto already derived, wrapped or encrypted.

/** `GET /v1/config`. */
export interface ServerConfig {
	version: number;
	allow_signup: boolean;
	turnstile_site_key: string | null;
}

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
		options?: ErrorOptions
	) {
		super(message, options);
	}
}

export type Fetch = (input: string, init?: RequestInit) => Promise<Response>;

export class ApiClient {
	/**
	 * [fetcher] defaults to the browser's own (a test passes a fake server); [base] is empty for the origin the app was served from,
	 * which is how whsp-server serves it and how the dev server proxies `/v1`.
	 */
	constructor(
		private readonly fetcher: Fetch = (input, init) => fetch(input, init),
		private readonly base = ''
	) {}

	async config(): Promise<ServerConfig> {
		return this.call('GET', '/v1/config', null, null, (o) => ({
			version: num(o, 'version'),
			allow_signup: bool(o, 'allow_signup'),
			turnstile_site_key: nullableStr(o, 'turnstile_site_key')
		}));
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

	private async call<T>(
		method: string,
		path: string,
		body: unknown,
		token: string | null,
		decode: (o: Json) => T
	): Promise<T> {
		const headers: Record<string, string> = { accept: 'application/json' };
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
		const requestId = response.headers.get('x-request-id');
		if (!response.ok) throw await refusal(response, requestId);
		if (response.status === 204) return decode({});
		try {
			return decode(obj(await response.json()));
		} catch (cause) {
			throw new ApiError(response.status, 'bad_response', 'The server sent an unexpected answer', null, requestId, {
				cause
			});
		}
	}
}

/** The refusal [response] carries, or one made from its status when the body isn't `{error, message}`. */
async function refusal(response: Response, requestId: string | null): Promise<ApiError> {
	const retryAfter = Number(response.headers.get('retry-after') ?? Number.NaN);
	const retryAfterSeconds = Number.isFinite(retryAfter) && retryAfter >= 0 ? retryAfter : null;
	try {
		const o = obj(await response.json());
		return new ApiError(response.status, str(o, 'error'), str(o, 'message'), retryAfterSeconds, requestId);
	} catch {
		return new ApiError(response.status, 'bad_response', `HTTP ${response.status}`, retryAfterSeconds, requestId);
	}
}

// ---- Decoding: the fields a route promises, with their types, or `bad_response` ----

type Json = Record<string, unknown>;

class Malformed extends Error {}

function obj(value: unknown): Json {
	if (typeof value !== 'object' || value === null || Array.isArray(value)) throw new Malformed('expected an object');
	return value as Json;
}

function str(o: Json, key: string): string {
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

function bool(o: Json, key: string): boolean {
	const value = o[key];
	if (typeof value !== 'boolean') throw new Malformed(`expected a boolean for ${key}`);
	return value;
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

function authSession(o: Json): AuthSession {
	return {
		account_id: str(o, 'account_id'),
		email: str(o, 'email'),
		token: str(o, 'token'),
		vault: vaultRecord(obj(o.vault))
	};
}
