import { graphemes } from './text';
import {
	isVaultEditable,
	NewerVaultError,
	readVault,
	topicKind,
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
// A vault a newer client wrote (its `version` past the one this app knows) is never opened (the page reloads for the current web),
// and never written either: every edit refuses it with a [NewerVaultError], so nothing that newer client keeps in it can be damaged
// (§4).

export const TOPIC_NAME_MAX = 64;

/** Why a topic name can't be used. */
export type TopicNameProblem = 'blank' | 'too_long' | 'taken';

/** Why the vault, as it now stands, refuses an edit: a name it can't take. */
export type VaultEditProblem = TopicNameProblem;

/** An edit the person asked for that the vault, as it now stands, refuses. */
export class VaultEditError extends Error {
	override readonly name = 'VaultEditError';

	constructor(readonly problem: VaultEditProblem) {
		super(`The vault refuses this edit: ${problem.replace('_', ' ')}`);
	}
}

/**
 * A webhook topic whose URL this vault doesn't hold (a token lost before it was saved): there is nothing to post to until New URL
 * makes one.
 */
export class WebhookUrlMissingError extends Error {
	override readonly name = 'WebhookUrlMissingError';

	constructor(readonly topicId: string) {
		super('No webhook URL for this topic in the vault');
	}
}

/**
 * A webhook topic's URL the server no longer takes (`404 unknown_topic` on a post): most likely replaced on another device. The
 * topic itself may well still be there.
 */
export class WebhookUrlStoppedError extends Error {
	override readonly name = 'WebhookUrlStoppedError';

	constructor(readonly topicId: string) {
		super('The server no longer takes this webhook URL');
	}
}

/**
 * A new webhook URL saved in the vault that the server hasn't taken (the call failed after the save): the old URL still works until
 * the next load of the topics sends the new one. [cause] is why.
 */
export class WebhookUrlUnsentError extends Error {
	override readonly name = 'WebhookUrlUnsentError';

	constructor(
		readonly topicId: string,
		override readonly cause: unknown
	) {
		super('The new webhook URL is saved but the server has not taken it');
	}
}

/** The typed view of [vault], when this app may change it; a [NewerVaultError] for a vault a newer client wrote. */
function editable(vault: VaultJson): TopicVault {
	const known = readVault(vault);
	if (!isVaultEditable(known)) throw new NewerVaultError(known.version);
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

/** How a new topic receives messages: sealed, or by webhook with the token the server gave when it was registered. */
export type NewTopicKind = { kind: 'sealed' } | { kind: 'webhook'; token: string };

const SEALED: NewTopicKind = { kind: 'sealed' };

/**
 * [vault] with a new topic named [name] on [keys], receiving messages the way [how] says, last in the list. Already there (a retried
 * save): unchanged.
 */
export function addTopic(
	vault: VaultJson,
	name: string,
	keys: TopicKeyPair,
	nowMs: number,
	how: NewTopicKind = SEALED
): VaultJson {
	const known = editable(vault);
	if (known.topics.some((t) => t.topic_id === keys.topicId)) return vault;
	const topic: VaultTopic = {
		topic_id: keys.topicId,
		name: checkName(known, name, null),
		icon: 'terminal',
		public_key: keys.publicKey,
		private_key: keys.privateKey,
		created_at_ms: nowMs,
		muted: false,
		// A sealed topic is written without `kind`, as core writes it: sealed is the default.
		...(how.kind === 'webhook' ? { kind: how.kind, webhook_token: how.token } : {})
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

/**
 * [vault] with webhook topic [topicId]'s URL ending in [token], after the server rotated it. Gone (deleted elsewhere), a sealed topic
 * or already so: unchanged.
 */
export function setWebhookToken(vault: VaultJson, topicId: string, token: string): VaultJson {
	const topic = editable(vault).topics.find((t) => t.topic_id === topicId);
	if (topic === undefined || topicKind(topic) !== 'webhook' || topic.webhook_token === token) return vault;
	return {
		...vault,
		topics: topicsOf(vault).map((t) => (t.topic_id === topicId ? { ...t, webhook_token: token } : t))
	};
}

/** The topic objects of [vault] as they are; [readVault] has already checked each is one. */
function topicsOf(vault: VaultJson): VaultJson[] {
	return Array.isArray(vault.topics) ? (vault.topics as VaultJson[]) : [];
}
