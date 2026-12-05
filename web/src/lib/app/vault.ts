import { graphemes } from './text';
import {
	isVaultEditable,
	readVault,
	type TopicKeyPair,
	type TopicVault,
	type VaultJson,
	type VaultTopic
} from '$lib/crypto';

// Edits to the decrypted Topic Vault, as pure functions of the vault they apply to. A save that meets `409 vault_conflict` applies
// the same edit again to the vault another device saved, so an edit names its topic by `topic_id` and makes its keys beforehand:
// applied twice, or to a vault that has moved on, it still means what the person asked for.
//
// An edit takes the vault as its JSON and changes only what it is about, the `topics` list and the one topic in it; every other
// field, top level or per topic, goes back as it was read, so a field a newer client added survives (docs/PROTOCOL.md §4). The
// checks read the typed view, which also refuses a vault that isn't one.
//
// A vault a newer client wrote (its `version` past the one this app knows) is read, never written: every edit refuses it, so nothing
// that newer client keeps in it can be damaged (§4).

export const TOPIC_NAME_MAX = 64;

/** Why a topic name can't be used. */
export type TopicNameProblem = 'blank' | 'too_long' | 'taken';

/** Why the vault, as it now stands, refuses an edit: a name it can't take, or a vault a newer client wrote. */
export type VaultEditProblem = TopicNameProblem | 'newer_vault';

/** An edit the person asked for that the vault, as it now stands, refuses. */
export class VaultEditError extends Error {
	override readonly name = 'VaultEditError';

	constructor(readonly problem: VaultEditProblem) {
		super(`The vault refuses this edit: ${problem.replace('_', ' ')}`);
	}
}

/** The typed view of [vault], when this app may change it; a [VaultEditError] for a vault a newer client wrote. */
function editable(vault: VaultJson): TopicVault {
	const known = readVault(vault);
	if (!isVaultEditable(known)) throw new VaultEditError('newer_vault');
	return known;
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
export function addTopic(vault: VaultJson, name: string, keys: TopicKeyPair, nowMs: number): VaultJson {
	const known = editable(vault);
	if (known.topics.some((t) => t.topic_id === keys.topicId)) return vault;
	const topic: VaultTopic = {
		topic_id: keys.topicId,
		name: checkName(known, name, null),
		icon: 'terminal',
		public_key: keys.publicKey,
		private_key: keys.privateKey,
		created_at_ms: nowMs,
		muted: false
	};
	return { ...vault, topics: [...topicsOf(vault), topic] };
}

/** [vault] with topic [topicId] named [name]. Gone (deleted elsewhere) or already so named: unchanged. */
export function renameTopic(vault: VaultJson, topicId: string, name: string): VaultJson {
	const known = editable(vault);
	const topic = known.topics.find((t) => t.topic_id === topicId);
	if (topic === undefined || topic.name === name.trim()) return vault;
	const trimmed = checkName(known, name, topicId);
	return { ...vault, topics: topicsOf(vault).map((t) => (t.topic_id === topicId ? { ...t, name: trimmed } : t)) };
}

/** [vault] without topic [topicId]. Already gone: unchanged. */
export function removeTopic(vault: VaultJson, topicId: string): VaultJson {
	if (!editable(vault).topics.some((t) => t.topic_id === topicId)) return vault;
	return { ...vault, topics: topicsOf(vault).filter((t) => t.topic_id !== topicId) };
}

/**
 * [vault] with topic [topicId] muted or not: a preference the server never sees, which leaves the topic out of `whsp sub` with no
 * topic. Gone (deleted elsewhere) or already so: unchanged.
 */
export function setTopicMuted(vault: VaultJson, topicId: string, muted: boolean): VaultJson {
	const topic = editable(vault).topics.find((t) => t.topic_id === topicId);
	if (topic === undefined || topic.muted === muted) return vault;
	return { ...vault, topics: topicsOf(vault).map((t) => (t.topic_id === topicId ? { ...t, muted } : t)) };
}

/** The topic objects of [vault] as they are; [readVault] has already checked each is one. */
function topicsOf(vault: VaultJson): VaultJson[] {
	return Array.isArray(vault.topics) ? (vault.topics as VaultJson[]) : [];
}
