import { describe, expect, test } from 'vitest';
import { ApiClient, ApiError, relayMessage, type Fetch } from './client';
import { ServerClock } from './serverClock';

function answering(status: number, body: unknown, headers: Record<string, string> = {}): Fetch {
	return () =>
		Promise.resolve(
			new Response(typeof body === 'string' ? body : JSON.stringify(body), {
				status,
				headers: { 'content-type': 'application/json', ...headers }
			})
		);
}

async function refusal(client: ApiClient): Promise<ApiError> {
	return client.config().then(
		() => {
			throw new Error('expected a refusal');
		},
		(error: unknown) => {
			if (!(error instanceof ApiError)) throw error;
			return error;
		}
	);
}

describe('api client', () => {
	test('a message keeps when it expires and one from an older server has no expiry', () => {
		const sent = { id: 'm1', topic_id: 't', version: 1, ciphertext: 'c', created_at_ms: 5, priority: 3 };
		expect(relayMessage({ ...sent, expires_at_ms: 9 })).toEqual({ ...sent, expires_at_ms: 9 });
		expect(relayMessage(sent)).toStrictEqual(sent);
		expect(() => relayMessage({ ...sent, expires_at_ms: 'soon' })).toThrow();
	});

	test('every answer tells the clock the server time and so does a refusal', async () => {
		const device = { now: 1_800_000_000_000 };
		const clock = new ServerClock(() => device.now);
		const sent = 'Fri, 15 Jan 2027 10:00:00 GMT';
		await new ApiClient(answering(200, { version: 1, allow_signup: true }, { date: sent }), '', clock).config();
		expect(clock.now()).toBe(Date.parse(sent) + 500);
		device.now += 60_000;
		await refusal(new ApiClient(answering(503, { error: 'x', message: 'x' }, { date: sent }), '', clock));
		expect(clock.now()).toBe(Date.parse(sent) + 500);
	});

	test('the config decodes with a missing site key as null and an older server with the default caps and no device cap', async () => {
		const client = new ApiClient(answering(200, { version: 1, allow_signup: true }));
		expect(await client.config()).toEqual({
			version: 1,
			allow_signup: true,
			turnstile_site_key: null,
			web_push_key: null,
			max_topic_count: 100,
			max_device_count: null,
			max_daily_message_count: null,
			max_ttl_seconds: 604_800,
			min_versions: { android: null, ios: null, cli: null, bridge: null },
			upgrade_monthly_url: null,
			upgrade_yearly_url: null
		});
	});

	test('a server says each platform minimum and null where it has none', async () => {
		const sent = {
			version: 1,
			allow_signup: true,
			min_versions: { android: '1.3.0', ios: null, cli: '1.3.0', bridge: null }
		};
		const client = new ApiClient(answering(200, sent));
		expect((await client.config()).min_versions).toEqual(sent.min_versions);
	});

	test('a webhook topic is registered with its kind public key token and vault revision', async () => {
		const seen: { url: string; init: RequestInit | undefined }[] = [];
		const client = new ApiClient((url, init) => {
			seen.push({ url, init });
			return Promise.resolve(new Response(null, { status: 201 }));
		});
		expect(await client.registerWebhookTopic('tok', 'topic-1', 'whsp_pub_x', 'whsp_hook_a', 7)).toBe(true);
		expect(seen[0]?.url).toBe('/v1/account/topics/topic-1');
		expect(seen[0]?.init?.method).toBe('PUT');
		expect(seen[0]?.init?.body).toBe(
			'{"kind":"webhook","public_key":"whsp_pub_x","webhook_token":"whsp_hook_a","vault_revision":7}'
		);
	});

	test('a webhook topic the account already held with that token is not new', async () => {
		const client = new ApiClient(() => Promise.resolve(new Response(null, { status: 204 })));
		expect(await client.registerWebhookTopic('tok', 'topic-1', 'whsp_pub_x', 'whsp_hook_a', 7)).toBe(false);
	});

	test('a new webhook token goes to its own route with the vault revision', async () => {
		const seen: string[] = [];
		const client = new ApiClient((url, init) => {
			seen.push(`${init?.method ?? ''} ${url} ${typeof init?.body === 'string' ? init.body : ''}`);
			return Promise.resolve(new Response(null, { status: 204 }));
		});
		await client.setWebhookToken('tok', 'topic-1', 'whsp_hook_b', 8);
		expect(seen).toEqual([
			'POST /v1/account/topics/topic-1/webhook-token {"webhook_token":"whsp_hook_b","vault_revision":8}'
		]);
	});

	test('the account status decodes the plan its caps and an unknown plan as free', async () => {
		const sent = {
			account_id: 'acct',
			email: 'ada@example.com',
			created_at_ms: 1,
			plan: 'gold',
			plan_ends_at_ms: null,
			renews: false,
			plan_granted: false,
			max_topic_count: 5,
			max_device_count: 3,
			max_daily_message_count: null,
			max_ttl_seconds: 86_400,
			topic_count: 2,
			today_message_count: 9,
			admin: false
		};
		const status = await new ApiClient(answering(200, sent)).account('tok');
		expect(status).toEqual({ ...sent, created_at_ms: undefined, plan: 'free' });
	});

	test('the admin list tells deleted accounts payments apart and an older server has none', async () => {
		const totals = {
			account_count: 0,
			pro_account_count: 0,
			monthly_count: 0,
			yearly_count: 0,
			topic_count: 0,
			device_count: 0,
			day_message_count: 0,
			week_message_count: 0,
			month_message_count: 0
		};
		const payment = { id: 'in_1', customer_id: 'cus_1', amount_cents: 300, currency: 'eur', paid_at_ms: 5 };
		const older = await new ApiClient(
			answering(200, { accounts: [], totals, unmatched_payments: [payment] })
		).adminAccounts('tok');
		expect(older.unmatched_payments).toEqual([{ ...payment, account_deleted: false }]);
		expect(older.live_deleted_subscriptions).toEqual([]);
		const newer = await new ApiClient(
			answering(200, {
				accounts: [],
				totals,
				unmatched_payments: [{ ...payment, account_deleted: true }],
				live_deleted_subscriptions: [{ id: 'sub_1', customer_id: null }]
			})
		).adminAccounts('tok');
		expect(newer.unmatched_payments).toEqual([{ ...payment, account_deleted: true }]);
		expect(newer.live_deleted_subscriptions).toEqual([{ id: 'sub_1', customer_id: null }]);
	});

	test('the account topics list each webhook topic with its token hash an unknown kind as sealed and which are paused', async () => {
		const client = new ApiClient(
			answering(200, {
				topics: [
					{ topic_id: 'a', kind: 'sealed', disabled: true },
					{ topic_id: 'b', kind: 'webhook', webhook_token_hash: 'h' },
					{ topic_id: 'c', kind: 'carrier-pigeon' }
				]
			})
		);
		expect(await client.topics('tok')).toEqual([
			{ topic_id: 'a', kind: 'sealed', disabled: true },
			{ topic_id: 'b', kind: 'webhook', webhook_token_hash: 'h', disabled: false },
			{ topic_id: 'c', kind: 'sealed', disabled: false }
		]);
	});

	test('an update required refusal is told to the page and still thrown', async () => {
		const client = new ApiClient(
			answering(426, { error: 'update_required', message: 'Update', platform: 'web', min_version: '9.0.0' })
		);
		let told = 0;
		client.onUpdateRequired = () => told++;
		expect(await refusal(client)).toMatchObject({ status: 426, code: 'update_required' });
		expect(told).toBe(1);
	});

	test('a webhook message is posted to the topic url without a session', async () => {
		const sent = { id: 'm1', expires_at_ms: 5 };
		const seen: RequestInit[] = [];
		const client = new ApiClient((url, init) => {
			expect(url).toBe('/v1/hook/whsp_hook_a');
			if (init !== undefined) seen.push(init);
			return answering(202, sent)(url, init);
		});
		expect(await client.publishWebhook('whsp_hook_a', { title: 'Door', priority: 4 })).toEqual(sent);
		expect(seen[0]?.headers).not.toHaveProperty('authorization');
		expect(seen[0]?.body).toBe('{"title":"Door","priority":4}');
	});

	test('the config carries the caps a server sets', async () => {
		const caps = { max_topic_count: 5, max_device_count: 3, max_daily_message_count: 250, max_ttl_seconds: 86_400 };
		const client = new ApiClient(answering(200, { version: 1, allow_signup: true, ...caps }));
		expect(await client.config()).toMatchObject(caps);
	});

	test('a server with no device cap says null', async () => {
		const client = new ApiClient(answering(200, { version: 1, allow_signup: true, max_device_count: null }));
		expect((await client.config()).max_device_count).toBeNull();
	});

	test('the device list decodes each device and the cap', async () => {
		const device = {
			id: 'browser-1',
			platform: 'web',
			sealed_name: 'c2VhbGVk',
			created_at_ms: 1,
			registered_at_ms: 2,
			expires_at_ms: 3
		};
		const unnamed = { ...device, id: 'phone-1', platform: 'android', sealed_name: null };
		const client = new ApiClient(answering(200, { devices: [device, unnamed], max_device_count: 3 }));
		expect(await client.devices('t')).toEqual({ devices: [device, unnamed], max_device_count: 3 });
		const uncapped = new ApiClient(answering(200, { devices: [] }));
		expect(await uncapped.devices('t')).toEqual({ devices: [], max_device_count: null });
	});

	test('a refusal at a cap carries the cap and its wait', async () => {
		const answer = { error: 'daily_limit', message: 'x', limit: 250 };
		const error = await refusal(new ApiClient(answering(403, answer, { 'retry-after': '600' })));
		expect([error.code, error.limit, error.retryAfterSeconds]).toEqual(['daily_limit', 250, 600]);
		expect((await refusal(new ApiClient(answering(403, { error: 'x', message: 'x' })))).limit).toBeNull();
	});

	test('a browser device is new on 201 and removing one the account lacks is false', async () => {
		const device = {
			platform: 'web' as const,
			push_token: 'https://fcm.googleapis.com/fcm/send/x',
			sealed_name: 'c2VhbGVk',
			muted_topic_ids: [],
			web_push_keys: { p256dh: 'key', auth: 'auth' }
		};
		expect(await new ApiClient(answering(201, {})).registerDevice('t', 'browser-1', device)).toBe(true);
		expect(
			await new ApiClient(() => Promise.resolve(new Response(null, { status: 204 }))).registerDevice(
				't',
				'browser-1',
				device
			)
		).toBe(false);
		const missing = answering(404, { error: 'not_found', message: 'This account has no such device' });
		expect(await new ApiClient(missing).removeDevice('t', 'browser-1')).toBe(false);
		await expect(
			new ApiClient(answering(401, { error: 'invalid_token', message: 'x' })).removeDevice('t', 'b-1')
		).rejects.toThrow(ApiError);
	});

	test('a refusal carries its code status retry after and request id', async () => {
		const client = new ApiClient(
			answering(429, { error: 'rate_limited', message: 'Slow down' }, { 'retry-after': '17', 'x-request-id': 'r1' })
		);
		const error = await refusal(client);
		expect([error.status, error.code, error.message, error.retryAfterSeconds, error.requestId]).toEqual([
			429,
			'rate_limited',
			'Slow down',
			17,
			'r1'
		]);
	});

	test('a refusal without the error json is a bad response with its status', async () => {
		const error = await refusal(new ApiClient(answering(502, '<html>Bad gateway</html>')));
		expect([error.status, error.code]).toEqual([502, 'bad_response']);
	});

	test('a success that is not the promised json is a bad response', async () => {
		const error = await refusal(new ApiClient(answering(200, { version: '1', allow_signup: true })));
		expect(error.code).toBe('bad_response');
	});

	test('no answer at all is unreachable with status zero', async () => {
		const error = await refusal(new ApiClient(() => Promise.reject(new TypeError('Failed to fetch'))));
		expect([error.status, error.code]).toEqual([0, 'unreachable']);
	});

	test('a request sends the bearer token and json and never caches', async () => {
		const seen: { url: string; init: RequestInit | undefined }[] = [];
		const client = new ApiClient((url, init) => {
			seen.push({ url, init });
			return answering(200, {
				revision: 2,
				encrypted_vault: 'v',
				password_wrapped_key: 'p',
				recovery_wrapped_key: 'r',
				updated_at_ms: 1
			})(url, init);
		}, 'https://whsp.example.com');
		await client.putVault('whsp_tok_x', 1, 'v');
		const { url, init } = seen[0] ?? { url: '', init: undefined };
		const headers = new Headers(init?.headers);
		expect(url).toBe('https://whsp.example.com/v1/account/vault');
		expect(init?.method).toBe('PUT');
		expect(init?.cache).toBe('no-store');
		expect(headers.get('authorization')).toBe('Bearer whsp_tok_x');
		expect(headers.get('content-type')).toBe('application/json');
		expect(headers.get('whsp-client')).toMatch(/^web\/\d+\.\d+\.\d+$/);
		expect(JSON.parse(typeof init?.body === 'string' ? init.body : '')).toEqual({
			expected_revision: 1,
			encrypted_vault: 'v'
		});
	});
});
