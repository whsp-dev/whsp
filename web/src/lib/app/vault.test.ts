import { describe, expect, test } from 'vitest';
import { readVault, type TopicKeyPair, type VaultJson } from '$lib/crypto';
import vectorsJson from '../../../../protocol/test-vectors.json?raw';
import {
	addTopic,
	removeTopic,
	renameTopic,
	setTopicMuted,
	setWebhookToken,
	TOPIC_NAME_MAX,
	topicNameProblem,
	VaultEditError
} from './vault';

const keys = (n: number): TopicKeyPair => ({
	topicId: `topic-id-number-${n}`,
	publicKey: `whsp_pub_${n}`,
	privateKey: `whsp_sec_${n}`
});
const empty: VaultJson = { version: 1, updated_at_ms: 0, topics: [] };
const withAlerts = addTopic(empty, 'Alerts', keys(1), 5);
const topics = (vault: VaultJson) => readVault(vault).topics;

describe('topic names', () => {
	test('a blank name is refused', () => {
		expect(topicNameProblem(readVault(empty), '   ')).toBe('blank');
	});

	test('a name over the limit is refused counting characters not bytes', () => {
		expect(topicNameProblem(readVault(empty), 'é'.repeat(TOPIC_NAME_MAX))).toBeNull();
		expect(topicNameProblem(readVault(empty), 'x'.repeat(TOPIC_NAME_MAX + 1))).toBe('too_long');
	});

	test('a name another topic has is taken whatever its case', () => {
		expect(topicNameProblem(readVault(withAlerts), ' alerts ')).toBe('taken');
	});

	test('a topic keeps its own name when it is renamed', () => {
		expect(topicNameProblem(readVault(withAlerts), 'ALERTS', 'topic-id-number-1')).toBeNull();
	});
});

describe('edits', () => {
	test('an added topic has its keys and a trimmed name and is not muted and sealed without saying so', () => {
		expect(topics(addTopic(empty, '  deploys ', keys(2), 7))).toEqual([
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

	test('a webhook topic is added with its token', () => {
		const [topic] = topics(addTopic(empty, 'door', keys(3), 7, { kind: 'webhook', token: 'whsp_hook_a' }));
		expect(topic).toMatchObject({ kind: 'webhook', webhook_token: 'whsp_hook_a' });
	});

	test('a new token replaces a webhook topic url and leaves a sealed topic alone', () => {
		const hooked = addTopic(withAlerts, 'door', keys(3), 7, { kind: 'webhook', token: 'whsp_hook_a' });
		const rotated = setWebhookToken(hooked, 'topic-id-number-3', 'whsp_hook_b');
		expect(topics(rotated)[1]?.webhook_token).toBe('whsp_hook_b');
		expect(setWebhookToken(rotated, 'topic-id-number-3', 'whsp_hook_b')).toBe(rotated);
		expect(setWebhookToken(hooked, 'topic-id-number-1', 'whsp_hook_b')).toBe(hooked);
		expect(setWebhookToken(hooked, 'gone', 'whsp_hook_b')).toBe(hooked);
	});

	test('adding the same keys twice adds one topic', () => {
		expect(addTopic(withAlerts, 'Alerts', keys(1), 9)).toBe(withAlerts);
	});

	test('adding a taken name throws a vault edit error', () => {
		expect(() => addTopic(withAlerts, 'alerts', keys(2), 9)).toThrow(VaultEditError);
	});

	test('a rename changes only that topic', () => {
		const two = addTopic(withAlerts, 'deploys', keys(2), 6);
		expect(topics(renameTopic(two, 'topic-id-number-2', 'ci')).map((t) => t.name)).toEqual(['Alerts', 'ci']);
	});

	test('renaming a topic that is gone or to its own name returns the vault as it was', () => {
		expect(renameTopic(withAlerts, 'gone', 'x')).toBe(withAlerts);
		expect(renameTopic(withAlerts, 'topic-id-number-1', ' Alerts ')).toBe(withAlerts);
	});

	test('muting and unmuting change only that topic', () => {
		const two = addTopic(withAlerts, 'deploys', keys(2), 6);
		const muted = setTopicMuted(two, 'topic-id-number-2', true);
		expect(topics(muted).map((t) => t.muted)).toEqual([false, true]);
		expect(topics(setTopicMuted(muted, 'topic-id-number-2', false))).toEqual(topics(two));
	});

	test('muting a topic that is gone or already muted returns the vault as it was', () => {
		expect(setTopicMuted(withAlerts, 'gone', true)).toBe(withAlerts);
		expect(setTopicMuted(withAlerts, 'topic-id-number-1', false)).toBe(withAlerts);
	});

	test('removing a topic that is gone returns the vault as it was', () => {
		expect(removeTopic(withAlerts, 'gone')).toBe(withAlerts);
		expect(topics(removeTopic(withAlerts, 'topic-id-number-1'))).toEqual([]);
	});
});

describe('fields a newer client wrote', () => {
	// The shared vector's vault (protocol/test-vectors.json): unknown fields at the top level and in its one topic.
	const newer = (JSON.parse(vectorsJson) as { unknown_fields_vector: { vault: VaultJson } }).unknown_fields_vector
		.vault;
	const id = topics(newer)[0]?.topic_id ?? '';
	const json = JSON.stringify(newer);
	const rawTopics = (vault: VaultJson) => vault.topics as unknown[];

	test('a rename changes the name of that topic and nothing else', () => {
		const name = `"name":"${topics(newer)[0]?.name ?? ''}"`;
		expect(JSON.stringify(renameTopic(newer, id, 'staging'))).toBe(json.replace(name, '"name":"staging"'));
	});

	test('an added topic goes last and every other field stays', () => {
		const added = addTopic(newer, 'ci', keys(3), 9);
		const topic = rawTopics(added).at(-1);
		expect(topic).toMatchObject({ topic_id: 'topic-id-number-3', name: 'ci' });
		expect(JSON.stringify(added)).toBe(JSON.stringify({ ...newer, topics: [...rawTopics(newer), topic] }));
	});

	test('a delete takes only that topic with it', () => {
		const added = addTopic(newer, 'ci', keys(3), 9);
		expect(removeTopic(added, 'topic-id-number-3')).toEqual(newer);
		expect(removeTopic(added, id)).toEqual({ ...newer, topics: rawTopics(added).slice(-1) });
	});

	test('a mute sets the muted field of that topic and nothing else', () => {
		expect(JSON.stringify(setTopicMuted(newer, id, false))).toBe(json.replace('"muted":true', '"muted":false'));
	});

	test('an edit that changes nothing returns the vault as it was', () => {
		expect(setTopicMuted(newer, id, true)).toBe(newer);
		expect(renameTopic(newer, id, topics(newer)[0]?.name ?? '')).toBe(newer);
		expect(removeTopic(newer, 'gone')).toBe(newer);
	});
});

describe('a vault a newer client wrote', () => {
	// The shared vector (protocol/test-vectors.json): `version` one past this app's, which it reads but never writes.
	const newerVersion = (JSON.parse(vectorsJson) as { newer_vault_vector: { vault: VaultJson } }).newer_vault_vector
		.vault;
	const id = topics(newerVersion)[0]?.topic_id ?? '';

	test('is read like any other', () => {
		expect(topics(newerVersion).map((t) => t.name)).toEqual(['prod-deploys']);
	});

	test('refuses every edit with newer_vault', () => {
		const edits = [
			() => addTopic(newerVersion, 'ci', keys(3), 9),
			() => renameTopic(newerVersion, id, 'staging'),
			() => removeTopic(newerVersion, id),
			() => setTopicMuted(newerVersion, id, true)
		];
		for (const edit of edits) expect(edit).toThrow(new VaultEditError('newer_vault'));
	});

	test('refuses even an edit that would change nothing', () => {
		expect(() => removeTopic(newerVersion, 'gone')).toThrow(VaultEditError);
		expect(() => setTopicMuted(newerVersion, id, false)).toThrow(VaultEditError);
	});
});
