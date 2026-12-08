import { WhspCryptoError } from './errors';
import { WhspProtocol } from './protocol';

// The JSON that travels inside the ciphertext. Field names are the wire's. Encoding writes every field in the order Kotlin declares
// it, defaults and nulls included (kotlinx.serialization with `encodeDefaults`), so the same value gives the same bytes on both
// sides. Decoding is Kotlin's too: unknown keys are ignored, a missing field takes its default, a wrong type is an error.

export interface NotificationAction {
	label: string;
	url: string;
}

export interface NotificationPayload {
	title: string | null;
	body: string;
	priority: number;
	tags: string[];
	click_url: string | null;
	actions: NotificationAction[];
	sent_at_ms: number | null;
	/** How it came, set by the server: `webhook` for a message it sealed on arrival; absent on everything else. */
	via?: string;
}

/** A payload to seal: only `body` is required, the rest take Kotlin's defaults. */
export type NotificationInput = Pick<NotificationPayload, 'body'> & Partial<NotificationPayload>;

/**
 * How a topic receives messages, fixed when it's made: `sealed` (sealed by the sender, end to end) or `webhook` (posted to a private
 * URL and sealed by the server as it arrives). A vault without the field is from before webhooks: every topic in it is sealed.
 */
export type TopicKind = 'sealed' | 'webhook';

export interface VaultTopic {
	topic_id: string;
	name: string;
	icon: string;
	public_key: string;
	private_key: string;
	created_at_ms: number;
	muted: boolean;
	/**
	 * How it receives messages ([TopicKind]); absent in a vault from before webhooks, which means `sealed` ([topicKind]). Read and
	 * written only when there, so a vault without it keeps its bytes.
	 */
	kind?: string;
	/** A webhook topic's current token, which its URL ends in (`/v1/hook/<token>`); absent or null on a sealed topic. */
	webhook_token?: string | null;
}

export type VaultTopicInput = Omit<VaultTopic, 'icon' | 'muted'> & Partial<Pick<VaultTopic, 'icon' | 'muted'>>;

/** How [topic] receives messages: `webhook` only when it says so, so a vault from before webhooks is all sealed. */
export function topicKind(topic: Pick<VaultTopic, 'kind'>): TopicKind {
	return topic.kind === 'webhook' ? 'webhook' : 'sealed';
}

export interface TopicVault {
	version: number;
	updated_at_ms: number;
	topics: VaultTopic[];
}

/**
 * A decrypted vault as the JSON object it is, every field kept, known or not. A client changes the part it knows and writes the rest
 * back as it read it, so it never drops what a newer client added (docs/PROTOCOL.md §4); [readVault] gives the typed view of it.
 * JavaScript holds a whole number exactly only up to 2^53, so an unknown field with a larger one would come back rounded.
 */
export type VaultJson = Readonly<Record<string, unknown>>;

export interface TopicVaultInput {
	version?: number;
	updated_at_ms: number;
	topics?: VaultTopicInput[];
}

export interface DeviceBundlePayload {
	account_id: string;
	email: string;
	token: string;
	vault_data_key: string;
}

// ---- Encoding ----

export function encodePayload(payload: NotificationInput): string {
	return JSON.stringify({
		title: payload.title ?? null,
		body: payload.body,
		priority: payload.priority ?? 3,
		tags: payload.tags ?? [],
		click_url: payload.click_url ?? null,
		actions: (payload.actions ?? []).map(({ label, url }) => ({ label, url })),
		sent_at_ms: payload.sent_at_ms ?? null,
		...(payload.via === undefined ? {} : { via: payload.via })
	});
}

export function encodeVault(vault: TopicVaultInput): string {
	return JSON.stringify({
		version: vault.version ?? WhspProtocol.VAULT_VERSION,
		updated_at_ms: vault.updated_at_ms,
		topics: (vault.topics ?? []).map((topic) => ({
			topic_id: topic.topic_id,
			name: topic.name,
			icon: topic.icon ?? 'terminal',
			public_key: topic.public_key,
			private_key: topic.private_key,
			created_at_ms: topic.created_at_ms,
			muted: topic.muted ?? false,
			...(topic.kind === undefined ? {} : { kind: topic.kind }),
			...(topic.webhook_token === undefined ? {} : { webhook_token: topic.webhook_token })
		}))
	});
}

export function encodeDeviceBundle(bundle: DeviceBundlePayload): string {
	return JSON.stringify({
		account_id: bundle.account_id,
		email: bundle.email,
		token: bundle.token,
		vault_data_key: bundle.vault_data_key
	});
}

// ---- Decoding ----

export function decodePayload(json: string): NotificationPayload {
	const o = object(parse(json), 'payload');
	return {
		title: nullableString(o, 'title'),
		body: string(o, 'body'),
		priority: integer(o, 'priority', 3),
		tags: list(o, 'tags', (item) => expectString(item, 'tags')),
		click_url: nullableString(o, 'click_url'),
		actions: list(o, 'actions', (item) => {
			const action = object(item, 'actions');
			return { label: string(action, 'label'), url: string(action, 'url') };
		}),
		sent_at_ms: nullableInteger(o, 'sent_at_ms'),
		...viaOf(o)
	};
}

/** The payload's `via`, only when the server set one, so a payload without it reads as it did before. */
function viaOf(o: Record<string, unknown>): { via?: string } {
	const via = nullableString(o, 'via');
	return via === null ? {} : { via };
}

export function decodeVault(json: string): TopicVault {
	return readVault(parseVaultJson(json));
}

/** The vault [json] holds, as its JSON object; [decodeVault] without the typed view. */
export function parseVaultJson(json: string): VaultJson {
	return object(parse(json), 'vault');
}

/** The typed view of [vault]: the fields this version knows, with their defaults; the rest are only in [vault]. */
export function readVault(vault: VaultJson): TopicVault {
	return {
		version: integer(vault, 'version', WhspProtocol.VAULT_VERSION),
		updated_at_ms: long(vault, 'updated_at_ms'),
		topics: list(vault, 'topics', (item) => {
			const topic = object(item, 'topics');
			const read: VaultTopic = {
				topic_id: string(topic, 'topic_id'),
				name: string(topic, 'name'),
				icon: string(topic, 'icon', 'terminal'),
				public_key: string(topic, 'public_key'),
				private_key: string(topic, 'private_key'),
				created_at_ms: long(topic, 'created_at_ms'),
				muted: boolean(topic, 'muted', false)
			};
			if (field(topic, 'kind') !== undefined) read.kind = string(topic, 'kind');
			if (field(topic, 'webhook_token') !== undefined) read.webhook_token = nullableString(topic, 'webhook_token');
			return read;
		})
	};
}

/**
 * The `version` of [vault]: [WhspProtocol.VAULT_VERSION] when it has none, and the largest Kotlin `Int` when it isn't a whole number
 * in that range, so a vault no client could have meant is never written either. Kotlin's `WhspAccountCrypto.vaultVersion`.
 */
export function vaultVersion(vault: VaultJson): number {
	const version = field(vault, 'version');
	if (version === undefined) return WhspProtocol.VAULT_VERSION;
	const whole =
		typeof version === 'number' && Number.isSafeInteger(version) && version >= INT_MIN && version <= INT_MAX;
	return whole ? version : INT_MAX;
}

/** Whether this client may change and save [vault]: only one whose version it knows. A newer vault is read, never written (§4). */
export function isVaultEditable(vault: TopicVault): boolean {
	return vault.version <= WhspProtocol.VAULT_VERSION;
}

export function decodeDeviceBundle(json: string): DeviceBundlePayload {
	const o = object(parse(json), 'device bundle');
	return {
		account_id: string(o, 'account_id'),
		email: string(o, 'email'),
		token: string(o, 'token'),
		vault_data_key: string(o, 'vault_data_key')
	};
}

type Json = Record<string, unknown>;

function parse(json: string): unknown {
	try {
		return JSON.parse(json);
	} catch (cause) {
		throw new WhspCryptoError('Decrypted data is not JSON', { cause });
	}
}

function object(value: unknown, what: string): Json {
	if (typeof value !== 'object' || value === null || Array.isArray(value)) {
		throw new WhspCryptoError(`Expected an object for ${what}`);
	}
	return value as Json;
}

/** [o]'s [key]; `undefined` when absent, which a caller turns into the default or an error. */
function field(o: Json, key: string): unknown {
	return Object.hasOwn(o, key) ? o[key] : undefined;
}

function expectString(value: unknown, key: string): string {
	if (typeof value !== 'string') throw new WhspCryptoError(`Expected a string for ${key}`);
	return value;
}

function string(o: Json, key: string, fallback?: string): string {
	const value = field(o, key);
	if (value === undefined && fallback !== undefined) return fallback;
	if (value === undefined) throw new WhspCryptoError(`Missing field ${key}`);
	return expectString(value, key);
}

function nullableString(o: Json, key: string): string | null {
	const value = field(o, key);
	return value === undefined || value === null ? null : expectString(value, key);
}

const INT_MIN = -(2 ** 31);
const INT_MAX = 2 ** 31 - 1;

/** A whole number: a Kotlin `Long` (as far as JavaScript holds one exactly), or with [int32] an `Int`. */
function expectInteger(value: unknown, key: string, int32 = false): number {
	const whole = typeof value === 'number' && Number.isSafeInteger(value);
	if (!whole || (int32 && (value < INT_MIN || value > INT_MAX)))
		throw new WhspCryptoError(`Expected an integer for ${key}`);
	return value;
}

/** A Kotlin `Int` field. */
function integer(o: Json, key: string, fallback: number): number {
	const value = field(o, key);
	return value === undefined ? fallback : expectInteger(value, key, true);
}

/** A required Kotlin `Long` field. */
function long(o: Json, key: string): number {
	const value = field(o, key);
	if (value === undefined) throw new WhspCryptoError(`Missing field ${key}`);
	return expectInteger(value, key);
}

function nullableInteger(o: Json, key: string): number | null {
	const value = field(o, key);
	return value === undefined || value === null ? null : expectInteger(value, key);
}

function boolean(o: Json, key: string, fallback: boolean): boolean {
	const value = field(o, key);
	if (value === undefined) return fallback;
	if (typeof value !== 'boolean') throw new WhspCryptoError(`Expected a boolean for ${key}`);
	return value;
}

function list<T>(o: Json, key: string, item: (value: unknown) => T): T[] {
	const value = field(o, key);
	if (value === undefined) return [];
	if (!Array.isArray(value)) throw new WhspCryptoError(`Expected a list for ${key}`);
	return value.map(item);
}
