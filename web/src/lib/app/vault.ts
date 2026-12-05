import { graphemes } from './text';
import type { TopicKeyPair, TopicVault, VaultTopic } from '$lib/crypto';

// Edits to the decrypted Topic Vault, as pure functions of the vault they apply to. A save that meets `409 vault_conflict` applies
// the same edit again to the vault another device saved, so an edit names its topic by `topic_id` and makes its keys beforehand:
// applied twice, or to a vault that has moved on, it still means what the person asked for.

export const TOPIC_NAME_MAX = 64;

/** Why a topic name can't be used. */
export type TopicNameProblem = 'blank' | 'too_long' | 'taken';

/** An edit the person asked for that the vault, as it now stands, refuses. */
export class VaultEditError extends Error {
	override readonly name = 'VaultEditError';

	constructor(readonly problem: TopicNameProblem) {
		super(`Topic name is ${problem.replace('_', ' ')}`);
	}
}

/** What's wrong with [name] in [vault] (ignoring topic [exceptId], the one being renamed), or `null`. */
export function topicNameProblem(
	vault: TopicVault,
	name: string,
	exceptId: string | null = null
): TopicNameProblem | null {
	const trimmed = name.trim();
	if (trimmed === '') return 'blank';
	if (graphemes(trimmed).length > TOPIC_NAME_MAX) return 'too_long';
	const lower = trimmed.toLowerCase();
	if (vault.topics.some((t) => t.topic_id !== exceptId && t.name.toLowerCase() === lower)) return 'taken';
	return null;
}

function checkName(vault: TopicVault, name: string, exceptId: string | null): string {
	const problem = topicNameProblem(vault, name, exceptId);
	if (problem !== null) throw new VaultEditError(problem);
	return name.trim();
}

/** [vault] with a new topic named [name] on [keys], last in the list. Already there (a retried save): unchanged. */
export function addTopic(vault: TopicVault, name: string, keys: TopicKeyPair, nowMs: number): TopicVault {
	if (vault.topics.some((t) => t.topic_id === keys.topicId)) return vault;
	const topic: VaultTopic = {
		topic_id: keys.topicId,
		name: checkName(vault, name, null),
		icon: 'terminal',
		public_key: keys.publicKey,
		private_key: keys.privateKey,
		created_at_ms: nowMs,
		muted: false
	};
	return { ...vault, topics: [...vault.topics, topic] };
}

/** [vault] with topic [topicId] named [name]. Gone (deleted elsewhere) or already so named: unchanged. */
export function renameTopic(vault: TopicVault, topicId: string, name: string): TopicVault {
	const topic = vault.topics.find((t) => t.topic_id === topicId);
	if (topic === undefined || topic.name === name.trim()) return vault;
	const trimmed = checkName(vault, name, topicId);
	return { ...vault, topics: vault.topics.map((t) => (t.topic_id === topicId ? { ...t, name: trimmed } : t)) };
}

/** [vault] without topic [topicId]. Already gone: unchanged. */
export function removeTopic(vault: TopicVault, topicId: string): TopicVault {
	if (!vault.topics.some((t) => t.topic_id === topicId)) return vault;
	return { ...vault, topics: vault.topics.filter((t) => t.topic_id !== topicId) };
}
