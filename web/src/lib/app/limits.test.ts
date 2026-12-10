import { describe, expect, it } from 'vitest';
import type { AccountStatus, AccountTopic, ServerConfig } from '$lib/api/client';
import { Limits, type LimitsSource } from './limits.svelte';

function status(plan: 'free' | 'pro', maxTopics: number): AccountStatus {
	return {
		account_id: 'acct',
		email: 'ada@example.com',
		plan,
		plan_ends_at_ms: null,
		renews: false,
		plan_granted: false,
		max_topic_count: maxTopics,
		max_device_count: 3,
		max_daily_message_count: 250,
		max_ttl_seconds: 86_400,
		topic_count: 1,
		today_message_count: 0,
		admin: false
	};
}

/** An answer the test settles when it chooses, to put two questions' answers in either order. */
function deferred<T>(): { promise: Promise<T>; resolve: (value: T) => void; reject: (error: unknown) => void } {
	let resolve: (value: T) => void = () => undefined;
	let reject: (error: unknown) => void = () => undefined;
	const promise = new Promise<T>((yes, no) => {
		resolve = yes;
		reject = no;
	});
	return { promise, resolve, reject };
}

/** A source whose account answers come from [answers], in the order asked; the topics are always [topics]. */
function source(answers: Promise<AccountStatus>[], topics: AccountTopic[] = []): LimitsSource {
	let asked = 0;
	return {
		config: () => Promise.reject<ServerConfig>(new Error('not asked')),
		account: () => {
			const answer = answers[asked++];
			return answer ?? Promise.reject(new Error('no more answers'));
		},
		topics: () => Promise.resolve(topics)
	};
}

describe('Limits', () => {
	it('keeps the newest answer when an older one arrives after it', async () => {
		const first = deferred<AccountStatus>();
		const second = deferred<AccountStatus>();
		const limits = new Limits(source([first.promise, second.promise]));
		const older = limits.refresh('tok');
		const newer = limits.refresh('tok');
		second.resolve(status('pro', 100));
		expect(await newer).toEqual(status('pro', 100));
		first.resolve(status('free', 5));
		expect(await older).toBeNull();
		expect(limits.plan?.plan).toBe('pro');
		expect(limits.topics).toBe(100);
	});

	it('drops an answer that arrives after forgetting the account', async () => {
		const answer = deferred<AccountStatus>();
		const limits = new Limits(source([answer.promise]));
		const asked = limits.refresh('tok');
		limits.forget();
		answer.resolve(status('pro', 100));
		expect(await asked).toBeNull();
		expect(limits.plan).toBeNull();
	});

	it('says a refresh failed until the next one is asked and an overtaken failure says nothing', async () => {
		const late = deferred<AccountStatus>();
		const limits = new Limits(
			source([Promise.reject(new Error('offline')), late.promise, Promise.resolve(status('free', 5))])
		);
		expect(await limits.refresh('tok')).toBeNull();
		expect(limits.failed).toBe(true);
		const overtaken = limits.refresh('tok');
		expect(limits.failed).toBe(false);
		await limits.refresh('tok');
		late.reject(new Error('offline'));
		await overtaken;
		expect(limits.failed).toBe(false);
		expect(limits.plan?.plan).toBe('free');
	});

	it('lists the paused topics', async () => {
		const limits = new Limits(
			source(
				[Promise.resolve(status('free', 1))],
				[
					{ topic_id: 'a', kind: 'sealed', disabled: false },
					{ topic_id: 'b', kind: 'sealed', disabled: true }
				]
			)
		);
		await limits.refresh('tok');
		expect(limits.paused).toEqual(['b']);
	});
});
