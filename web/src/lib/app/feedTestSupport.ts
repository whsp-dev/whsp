import { open, type TopicKeyPair } from '$lib/crypto';
import { Feed, type FeedTopic } from './feed.svelte';
import { FakeRelay, harness } from './inboxTestSupport';

// What the list's tests share: a fake relay with messages in it, and a feed on it whose openings are counted.

export const topic = (keys: TopicKeyPair, muted = false): FeedTopic => ({
	topic_id: keys.topicId,
	private_key: keys.privateKey,
	muted
});

/** A relay holding [count] messages `n0` (oldest) to `n<count - 1>`, spread over [keys] in turn. */
export async function relayWith(count: number, ...keys: TopicKeyPair[]): Promise<FakeRelay> {
	const relay = new FakeRelay();
	for (let i = 0; i < count; i++) {
		const k = keys[i % keys.length];
		if (k === undefined) throw new Error('no keys');
		await relay.publish(k, { body: `n${String(i)}`, tags: i % 10 === 0 ? ['tenth'] : [] }, i % 4 === 0 ? 5 : 3);
	}
	return relay;
}

/** A started inbox on [relay] and a feed on it whose openings are counted, and wait for what [gate] gives. */
export async function shown(
	relay: FakeRelay,
	topics: readonly TopicKeyPair[],
	gate: () => Promise<void> | null = () => null,
	searchMatches?: number
) {
	const h = harness(relay);
	await h.connect(
		'whsp_tok_x',
		'acct-1',
		topics.map((k) => k.topicId)
	);
	await h.replay();
	const opened = { count: 0 };
	const feed = new Feed(h.inbox, {
		...(searchMatches === undefined ? {} : { searchMatches }),
		openMessage: async (key, topicId, ciphertext) => {
			opened.count++;
			await gate();
			return open(key, topicId, ciphertext);
		}
	});
	feed.start(topics.map((k) => topic(k)));
	await feed.settled();
	return { ...h, feed, opened };
}

export function bodies(feed: Feed): string[] {
	return feed.pages.flatMap((p) => p.entries.map((e) => feed.opened.get(e.id)?.payload.body ?? '?'));
}
