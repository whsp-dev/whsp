import { describe, expect, test } from 'vitest';
import { parseLiveEvent } from '$lib/app/live';
import { ApiClient, ApiError, type Fetch } from './client';

// protocol/api-examples/ is what the server really answers on each route and sends on the account socket (written by the server's
// ApiExamplesTest with WHSP_UPDATE_EXAMPLES=1): every one must decode here, and every field the web reads must be one the server
// sends, since a decoder that defaults a missing field would otherwise hide a rename.
const files = import.meta.glob<string>('../../../../protocol/api-examples/*.json', {
	query: '?raw',
	import: 'default',
	eager: true
});

interface Example {
	request: string;
	status: number;
	body: unknown;
}

const examples = new Map(
	Object.entries(files).map(([path, text]) => {
		const name = path.slice(path.lastIndexOf('/') + 1, -'.json'.length);
		return [name, JSON.parse(text) as Example] as const;
	})
);

const SESSION = 'session-token';

/** Each HTTP example's route, as the web app calls it, giving what the app decodes in the shape of the body it came from. */
const calls: Record<string, (client: ApiClient) => Promise<unknown>> = {
	config: (c) => c.config(),
	account: (c) => c.account(SESSION),
	'admin-accounts': (c) => c.adminAccounts(SESSION),
	signup: (c) =>
		c.signup({
			email: 'a@example.com',
			auth_key: 'k',
			recovery_auth_key: 'r',
			encrypted_vault: 'v',
			password_wrapped_key: 'p',
			recovery_wrapped_key: 'w',
			turnstile_token: 't'
		}),
	login: (c) => c.login('a@example.com', 'k'),
	vault: (c) => c.vault(SESSION),
	'put-vault': (c) => c.putVault(SESSION, 1, 'v'),
	'recover-challenge': (c) => c.recoverChallenge('a@example.com', 'r'),
	'recover-complete': (c) =>
		c.recoverComplete({
			email: 'a@example.com',
			recovery_auth_key: 'r',
			new_auth_key: 'k',
			new_recovery_auth_key: 'n',
			encrypted_vault: 'v',
			new_password_wrapped_key: 'p',
			new_recovery_wrapped_key: 'w'
		}),
	'pairing-lookup': (c) => c.lookupPairing(SESSION, 'ABCD-EFGH'),
	'pairing-mint-token': (c) => c.mintCliToken(SESSION, 'ABCD-EFGH'),
	topics: (c) => c.topics(SESSION).then((topics) => ({ topics })),
	devices: (c) => c.devices(SESSION),
	publish: (c) => c.publish('topic', { version: 1, ciphertext: 'c', ttl_seconds: 3600, priority: 3 }),
	'publish-webhook': (c) => c.publishWebhook('whsp_hook_x', { body: 'b' }),
	history: (c) => c.history(SESSION, { limit: 50, before: null, topic: null, minPriority: 1 }),
	refusal: (c) => c.account(SESSION),
	'refusal-limit': (c) => c.registerTopic(SESSION, 'topic')
};

/** The account socket's events, by example: each must parse to its own `type`. */
const events: Record<string, string> = {
	'live-message': 'message',
	'live-synced': 'synced',
	'live-pong': 'pong',
	'live-removed': 'removed',
	'live-topic-removed': 'topic_removed'
};

/**
 * Fields the server leaves out while they hold their default (docs/PROTOCOL.md), by example, so no example need carry them: a topic
 * is `disabled` only while paused.
 */
const omittedByDefault: Record<string, string[]> = { topics: ['disabled'] };

function answering(example: Example): Fetch {
	return () =>
		Promise.resolve(
			new Response(JSON.stringify(example.body), {
				status: example.status,
				headers: { 'content-type': 'application/json' }
			})
		);
}

/** The paths of fields in [decoded] that [sent] lacks, but for those in [omitted], looking into objects and arrays alike. */
function unsent(decoded: unknown, sent: unknown, omitted: string[] = [], at = 'body'): string[] {
	if (Array.isArray(decoded)) {
		if (!Array.isArray(sent)) return [at];
		return decoded.flatMap((item, i) => unsent(item, sent[i], omitted, `${at}[${String(i)}]`));
	}
	if (typeof decoded !== 'object' || decoded === null) return [];
	if (typeof sent !== 'object' || sent === null || Array.isArray(sent)) return [at];
	const fields = sent as Record<string, unknown>;
	return Object.entries(decoded).flatMap(([key, value]) => {
		if (key in fields) return unsent(value, fields[key], omitted, `${at}.${key}`);
		return omitted.includes(key) ? [] : [`${at}.${key}`];
	});
}

function exampleNamed(name: string): Example {
	const example = examples.get(name);
	if (example === undefined) throw new Error(`no protocol/api-examples/${name}.json`);
	return example;
}

describe('api examples', () => {
	test('every example the server recorded is read here and every one read here was recorded', () => {
		expect([...examples.keys()].sort()).toEqual([...Object.keys(calls), ...Object.keys(events)].sort());
	});

	test('the unsent check looks into arrays and objects and spares only the fields named', () => {
		const sent = { items: [{ a: 1 }], b: { c: 2 } };
		expect(unsent({ items: [{ a: 1, x: 0 }], b: { c: 2, d: null } }, sent, ['x'])).toEqual(['body.b.d']);
		expect(unsent({ items: [{ a: 1 }], b: { c: 2 } }, sent)).toEqual([]);
	});

	for (const [name, call] of Object.entries(calls)) {
		test(`the server's ${name} answer decodes from fields it sends`, async () => {
			const example = exampleNamed(name);
			const client = new ApiClient(answering(example));
			if (example.status >= 400) {
				const body = example.body as { error: string; limit?: number };
				const error: unknown = await call(client).catch((e: unknown) => e);
				expect(error).toBeInstanceOf(ApiError);
				expect(error).toMatchObject({ status: example.status, code: body.error, limit: body.limit ?? null });
				return;
			}
			const decoded = await call(client);
			expect(unsent(decoded, example.body, omittedByDefault[name])).toEqual([]);
		});
	}

	for (const [name, type] of Object.entries(events)) {
		test(`the account socket's ${type} event parses from fields it sends`, () => {
			const example = exampleNamed(name);
			const event = parseLiveEvent(JSON.stringify(example.body));
			if (event === null) throw new Error(`${name} did not parse`);
			expect(event.type).toBe(type);
			// A message event carries the message's fields beside its type; the app keeps them as one message.
			const decoded = event.type === 'message' ? { type: event.type, ...event.message } : event;
			expect(unsent(decoded, example.body)).toEqual([]);
		});
	}
});
