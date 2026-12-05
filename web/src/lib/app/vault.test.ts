import { describe, expect, test } from 'vitest';
import type { TopicKeyPair, TopicVault } from '$lib/crypto';
import { addTopic, removeTopic, renameTopic, TOPIC_NAME_MAX, topicNameProblem, VaultEditError } from './vault';

const keys = (n: number): TopicKeyPair => ({
	topicId: `topic-id-number-${n}`,
	publicKey: `whsp_pub_${n}`,
	privateKey: `whsp_sec_${n}`
});
const empty: TopicVault = { version: 1, updated_at_ms: 0, topics: [] };
const withAlerts = addTopic(empty, 'Alerts', keys(1), 5);

describe('topic names', () => {
	test('a blank name is refused', () => {
		expect(topicNameProblem(empty, '   ')).toBe('blank');
	});

	test('a name over the limit is refused counting characters not bytes', () => {
		expect(topicNameProblem(empty, 'é'.repeat(TOPIC_NAME_MAX))).toBeNull();
		expect(topicNameProblem(empty, 'x'.repeat(TOPIC_NAME_MAX + 1))).toBe('too_long');
	});

	test('a name another topic has is taken whatever its case', () => {
		expect(topicNameProblem(withAlerts, ' alerts ')).toBe('taken');
	});

	test('a topic keeps its own name when it is renamed', () => {
		expect(topicNameProblem(withAlerts, 'ALERTS', 'topic-id-number-1')).toBeNull();
	});
});

describe('edits', () => {
	test('an added topic has its keys and a trimmed name and is not muted', () => {
		expect(addTopic(empty, '  deploys ', keys(2), 7).topics).toEqual([
			{
				topic_id: 'topic-id-number-2',
				name: 'deploys',
				icon: 'terminal',
				public_key: 'whsp_pub_2',
				private_key: 'whsp_sec_2',
				created_at_ms: 7,
				muted: false
			}
		]);
	});

	test('adding the same keys twice adds one topic', () => {
		expect(addTopic(withAlerts, 'Alerts', keys(1), 9)).toBe(withAlerts);
	});

	test('adding a taken name throws a vault edit error', () => {
		expect(() => addTopic(withAlerts, 'alerts', keys(2), 9)).toThrow(VaultEditError);
	});

	test('a rename changes only that topic', () => {
		const two = addTopic(withAlerts, 'deploys', keys(2), 6);
		expect(renameTopic(two, 'topic-id-number-2', 'ci').topics.map((t) => t.name)).toEqual(['Alerts', 'ci']);
	});

	test('renaming a topic that is gone or to its own name returns the vault as it was', () => {
		expect(renameTopic(withAlerts, 'gone', 'x')).toBe(withAlerts);
		expect(renameTopic(withAlerts, 'topic-id-number-1', ' Alerts ')).toBe(withAlerts);
	});

	test('removing a topic that is gone returns the vault as it was', () => {
		expect(removeTopic(withAlerts, 'gone')).toBe(withAlerts);
		expect(removeTopic(withAlerts, 'topic-id-number-1').topics).toEqual([]);
	});
});
