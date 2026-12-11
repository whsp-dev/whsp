import { describe, expect, test, vi } from 'vitest';
import { ApiClient, ApiError, type Fetch } from '$lib/api/client';
import {
	decodeKeyBase64Url,
	decryptVault,
	decryptVaultJson,
	decryptVaultText,
	deriveMasterKeys,
	encryptVaultJson,
	generatePairingKeyPair,
	NewerVaultError,
	open,
	openDeviceBundle,
	seal,
	topicKind,
	unwrapVaultDataKey,
	WhspCryptoError,
	type PairingKeyPair,
	type VaultJson
} from '$lib/crypto';
import { encodeBase64Url } from '$lib/crypto/base64url';
import { utf8 } from '$lib/crypto/bytes';
import { gcmSeal } from '$lib/crypto/primitives';
import { FakeWhspServer } from '$lib/testing/fakeWhspServer';
import { memoryEmailMemory, SAVE_ATTEMPTS, Session, type EmailMemory } from './session.svelte';
import { WebhookUrlMissingError, WebhookUrlStoppedError, WebhookUrlUnsentError } from './vault';

// Each session runs the real crypto against an in-memory server through the real ApiClient. PBKDF2 runs 1,000 rounds instead of
// 600,000 to keep the suite quick; the account only has to use the same number throughout.

const EMAIL = 'ada@example.com';
const PASSWORD = 'correct horse battery staple';

// A clock that moves on every reading, so no two saves share an `updated_at_ms`.
let clock = 1_800_000_000_000;

function device(
	server: FakeWhspServer,
	remembered: EmailMemory = memoryEmailMemory(),
	forget?: () => Promise<void>,
	reloadForUpdate?: () => boolean
): Session {
	return new Session({
		api: new ApiClient(server.fetch),
		remembered,
		forget,
		iterations: 1000,
		now: () => clock++,
		reloadForUpdate
	});
}

async function signedUp(): Promise<{ server: FakeWhspServer; session: Session; recoveryKey: string }> {
	const server = new FakeWhspServer();
	const session = device(server);
	const recoveryKey = await session.signUp(EMAIL, PASSWORD, null);
	return { server, session, recoveryKey };
}

function names(session: Session): string[] {
	return session.vault?.topics.map((t) => t.name) ?? [];
}

/**
 * A client newer than this one, signed in to the same account: it reads and writes the vault as JSON, and adds fields this version
 * doesn't know.
 */
async function newerClient(server: FakeWhspServer) {
	const api = new ApiClient(server.fetch);
	const master = await deriveMasterKeys(EMAIL, PASSWORD, 1000);
	const { token, vault } = await api.login(EMAIL, master.authKey);
	const key = await unwrapVaultDataKey(master.passwordUnlockKey, vault.password_wrapped_key, 'password');
	return {
		read: async (): Promise<VaultJson> => decryptVaultJson(key, (await api.vault(token)).encrypted_vault),
		text: async (): Promise<string> => decryptVaultText(key, (await api.vault(token)).encrypted_vault),
		write: async (change: (vault: VaultJson) => VaultJson): Promise<void> => {
			const record = await api.vault(token);
			const changed = change(await decryptVaultJson(key, record.encrypted_vault));
			await api.putVault(token, record.revision, await encryptVaultJson(key, changed));
		},
		/**
		 * Writes the vault as a newer vault format, `version` one past this app's. [encryptVaultJson] rightly refuses that, so this
		 * stand-in for the newer client seals it with the AES-GCM step underneath.
		 */
		upgrade: async (): Promise<void> => {
			const record = await api.vault(token);
			const vault = { ...(await decryptVaultJson(key, record.encrypted_vault)), version: 2, folders: [] };
			const sealed = await gcmSeal(key, utf8(JSON.stringify(vault)), utf8('whsp-vault-v1'));
			await api.putVault(token, record.revision, encodeBase64Url(sealed));
		}
	};
}

/** [vault] with `theme` at the top level and, in each topic, `color` set to the topic's name. */
function withNewerFields(vault: VaultJson): VaultJson {
	const topics = (vault.topics as VaultJson[]).map((t) => ({ ...t, color: t.name }));
	return { ...vault, theme: 'paper', topics };
}

/** Each topic's name and `color`, from the JSON as a newer client reads it. */
function namesAndColors(vault: VaultJson): unknown[][] {
	return (vault.topics as VaultJson[]).map((t) => [t.name, t.color]);
}

async function refusal(promise: Promise<unknown>): Promise<unknown> {
	return promise.then(
		() => {
			throw new Error('expected a refusal');
		},
		(error: unknown) => error
	);
}

describe('accounts', () => {
	test('a sign-up opens an empty vault and gives a recovery key', async () => {
		const { session, recoveryKey } = await signedUp();
		expect(session.status).toBe('unlocked');
		expect(session.email).toBe(EMAIL);
		expect(session.vault?.topics).toEqual([]);
		expect(recoveryKey).toMatch(/^whsp_rec_[A-Za-z0-9_-]{43}$/);
	});

	test('the email is normalised before the server sees it', async () => {
		const server = new FakeWhspServer();
		await device(server).signUp('  Ada@Example.COM ', PASSWORD, null);
		expect([...server.accounts.keys()]).toEqual([EMAIL]);
	});

	test('signing in on another device opens the same topics', async () => {
		const { server, session } = await signedUp();
		await session.addTopic('alerts');
		const other = device(server);
		await other.signIn(EMAIL, PASSWORD);
		expect(names(other)).toEqual(['alerts']);
		expect(other.vault?.topics[0]?.private_key).toBe(session.vault?.topics[0]?.private_key);
	});

	test('a wrong password is refused with invalid_credentials and opens nothing', async () => {
		const { server } = await signedUp();
		const other = device(server);
		const error = await refusal(other.signIn(EMAIL, 'not the password'));
		expect(error).toBeInstanceOf(ApiError);
		expect((error as ApiError).code).toBe('invalid_credentials');
		expect(other.status).toBe('signed-out');
		expect(other.vault).toBeNull();
	});

	test('a sign-up with a taken email is refused with email_taken', async () => {
		const { server } = await signedUp();
		const error = await refusal(device(server).signUp(EMAIL, 'another password', null));
		expect((error as ApiError).code).toBe('email_taken');
	});

	test('only the email is remembered and a new page load starts locked', async () => {
		const remembered = memoryEmailMemory();
		const server = new FakeWhspServer();
		await device(server, remembered).signUp(EMAIL, PASSWORD, null);
		expect(remembered.get()).toBe(EMAIL);

		const reloaded = device(server, remembered);
		expect(reloaded.status).toBe('locked');
		expect(reloaded.email).toBe(EMAIL);
		expect(reloaded.vault).toBeNull();
		await reloaded.signIn(EMAIL, PASSWORD);
		expect(reloaded.status).toBe('unlocked');
	});

	test('signing out forgets the email and the cache and revokes the token', async () => {
		const remembered = memoryEmailMemory();
		const server = new FakeWhspServer();
		let forgotten = 0;
		const session = device(server, remembered, () => {
			forgotten++;
			return Promise.resolve();
		});
		await session.signUp(EMAIL, PASSWORD, null);
		expect(session.accountId).not.toBeNull();
		await session.signOut();
		expect(forgotten).toBe(1);
		expect(session.accountId).toBeNull();
		expect(session.status).toBe('signed-out');
		expect(session.email).toBeNull();
		expect(session.vault).toBeNull();
		expect(remembered.get()).toBeNull();
		expect(server.tokens.size).toBe(0);
	});

	test('forgetting the email on the lock screen leaves a blank sign-in and no cache', () => {
		let forgotten = 0;
		const session = device(new FakeWhspServer(), memoryEmailMemory(EMAIL), () => {
			forgotten++;
			return Promise.resolve();
		});
		session.forgetEmail();
		expect(forgotten).toBe(1);
		expect(session.status).toBe('signed-out');
		expect(session.email).toBeNull();
	});

	test('a revoked token locks the session and keeps the email', async () => {
		const { server, session } = await signedUp();
		server.revokeSessions(EMAIL);
		const error = await refusal(session.addTopic('alerts'));
		expect((error as ApiError).code).toBe('invalid_token');
		expect(session.status).toBe('locked');
		expect(session.expired).toBe(true);
		expect(session.email).toBe(EMAIL);
		expect(session.vault).toBeNull();
	});
});

describe('deleting the account', () => {
	test('the password deletes the account everywhere and leaves nothing here', async () => {
		const remembered = memoryEmailMemory();
		const server = new FakeWhspServer();
		let forgotten = 0;
		const session = device(server, remembered, () => {
			forgotten++;
			return Promise.resolve();
		});
		await session.signUp(EMAIL, PASSWORD, null);
		await session.addTopic('alerts');
		const elsewhere = device(server);
		await elsewhere.signIn(EMAIL, PASSWORD);

		await session.deleteAccount(PASSWORD);
		expect(session.status).toBe('signed-out');
		expect(session.deleted).toBe(true);
		expect(forgotten).toBe(1);
		expect(session.email).toBeNull();
		expect(session.vault).toBeNull();
		expect(remembered.get()).toBeNull();
		expect(server.accounts.size).toBe(0);
		expect(server.tokens.size).toBe(0);
		expect(server.topics.size).toBe(0);
		expect(server.calls).toContain('DELETE /v1/account');

		const error = await refusal(elsewhere.addTopic('backups'));
		expect((error as ApiError).code).toBe('invalid_token');
		await expect(device(server).signIn(EMAIL, PASSWORD)).rejects.toMatchObject({ code: 'invalid_credentials' });
	});

	test('a wrong password deletes nothing and keeps the session open', async () => {
		const { server, session } = await signedUp();
		const error = await refusal(session.deleteAccount('not my password'));
		expect((error as ApiError).code).toBe('invalid_credentials');
		expect(session.status).toBe('unlocked');
		expect(session.deleted).toBe(false);
		expect(server.accounts.size).toBe(1);
	});

	test('signing in again clears the note that the account was deleted', async () => {
		const { session } = await signedUp();
		await session.deleteAccount(PASSWORD);
		await session.signUp(EMAIL, PASSWORD, null);
		expect(session.deleted).toBe(false);
	});
});

describe('recovery', () => {
	test('the recovery key sets a new password and is replaced by a new one', async () => {
		const { server, session, recoveryKey } = await signedUp();
		await session.addTopic('alerts');
		const recovering = device(server);
		const ticket = await recovering.startRecovery(EMAIL, recoveryKey);
		const newRecoveryKey = await recovering.finishRecovery(ticket, 'a new long passphrase');

		expect(recovering.status).toBe('unlocked');
		expect(names(recovering)).toEqual(['alerts']);
		expect(newRecoveryKey).not.toBe(recoveryKey);

		const later = device(server);
		expect(((await refusal(later.signIn(EMAIL, PASSWORD))) as ApiError).code).toBe('invalid_credentials');
		expect(((await refusal(later.startRecovery(EMAIL, recoveryKey))) as ApiError).code).toBe('invalid_recovery_key');
		await later.signIn(EMAIL, 'a new long passphrase');
		expect(names(later)).toEqual(['alerts']);
		await later.startRecovery(EMAIL, newRecoveryKey);
	});

	test('recovery ends the sessions of other devices', async () => {
		const { server, session, recoveryKey } = await signedUp();
		const recovering = device(server);
		await recovering.finishRecovery(await recovering.startRecovery(EMAIL, recoveryKey), 'a new long passphrase');
		await refusal(session.addTopic('alerts'));
		expect(session.status).toBe('locked');
	});

	test('a recovery key that is not one is refused before the server is asked', async () => {
		const { server } = await signedUp();
		const before = server.calls.length;
		const error = await refusal(device(server).startRecovery(EMAIL, 'whsp_rec_short'));
		expect(error).toBeInstanceOf(WhspCryptoError);
		expect(server.calls.length).toBe(before);
	});

	test('recovery for an unknown email is refused with invalid_recovery_key', async () => {
		const { server, recoveryKey } = await signedUp();
		const error = await refusal(device(server).startRecovery('bob@example.com', recoveryKey));
		expect((error as ApiError).code).toBe('invalid_recovery_key');
	});
});

describe('vault edits', () => {
	test('topics are added renamed and deleted with keys made in the browser', async () => {
		const { session } = await signedUp();
		await session.addTopic('alerts');
		const topic = session.vault?.topics[0];
		expect(topic?.public_key).toMatch(/^whsp_pub_/);
		expect(topic?.private_key).toMatch(/^whsp_sec_/);
		await session.renameTopic(topic?.topic_id ?? '', 'pager');
		expect(names(session)).toEqual(['pager']);
		await session.deleteTopic(topic?.topic_id ?? '');
		expect(names(session)).toEqual([]);
	});

	test('every save names the revision it read', async () => {
		const { server, session } = await signedUp();
		await session.addTopic('one');
		await session.addTopic('two');
		expect(server.accounts.get(EMAIL)?.vault.revision).toBe(3);
	});

	test('a save that loses a race re-reads the vault and applies the edit again', async () => {
		const { server, session } = await signedUp();
		const other = device(server);
		await other.signIn(EMAIL, PASSWORD);
		await other.addTopic('from the laptop');

		await session.addTopic('from the phone');
		expect(names(session)).toEqual(['from the laptop', 'from the phone']);
		await other.signIn(EMAIL, PASSWORD);
		expect(names(other)).toEqual(['from the laptop', 'from the phone']);
	});

	test('a retried edit that no longer applies changes nothing', async () => {
		const { server, session } = await signedUp();
		await session.addTopic('alerts');
		const id = session.vault?.topics[0]?.topic_id ?? '';
		const other = device(server);
		await other.signIn(EMAIL, PASSWORD);
		await other.deleteTopic(id);

		const revision = server.accounts.get(EMAIL)?.vault.revision;
		await session.renameTopic(id, 'pager');
		expect(names(session)).toEqual([]);
		expect(server.accounts.get(EMAIL)?.vault.revision).toBe(revision);
	});

	test('a name another device took in the meantime is refused after the re-read', async () => {
		const { server, session } = await signedUp();
		const other = device(server);
		await other.signIn(EMAIL, PASSWORD);
		await other.addTopic('Alerts');
		const error = await refusal(session.addTopic('alerts'));
		expect(error).toMatchObject({ name: 'VaultEditError', problem: 'taken' });
		expect(names(session)).toEqual(['Alerts']);
	});

	test(`a save gives up with vault_conflict after ${SAVE_ATTEMPTS} lost races`, async () => {
		const { server, session } = await signedUp();
		server.interferingSaves = SAVE_ATTEMPTS;
		const error = await refusal(session.addTopic('alerts'));
		expect((error as ApiError).code).toBe('vault_conflict');
		expect(server.calls.filter((c) => c === 'PUT /v1/account/vault')).toHaveLength(SAVE_ATTEMPTS);
		expect(session.status).toBe('unlocked');
	});

	test('a topic is muted and unmuted and the other devices see it', async () => {
		const { server, session } = await signedUp();
		await session.addTopic('alerts');
		const id = session.vault?.topics[0]?.topic_id ?? '';
		await session.setTopicMuted(id, true);
		expect(session.vault?.topics[0]?.muted).toBe(true);
		const other = device(server);
		await other.signIn(EMAIL, PASSWORD);
		expect(other.vault?.topics[0]?.muted).toBe(true);

		const revision = server.accounts.get(EMAIL)?.vault.revision;
		await session.setTopicMuted(id, true);
		expect(server.accounts.get(EMAIL)?.vault.revision).toBe(revision);
		await session.setTopicMuted(id, false);
		await other.signIn(EMAIL, PASSWORD);
		expect(other.vault?.topics[0]?.muted).toBe(false);
	});

	test('two edits started together both land', async () => {
		const { server, session } = await signedUp();
		await Promise.all([session.addTopic('one'), session.addTopic('two')]);
		// Each makes its keys first, so either can reach the save queue first.
		expect(names(session).toSorted()).toEqual(['one', 'two']);
		expect(server.calls).not.toContain('GET /v1/account/vault');
	});
});

describe('topics made on another device', () => {
	test('a topic made on another device reaches this one when the vault is fetched again', async () => {
		const { server, session } = await signedUp();
		await session.addTopic('alerts');
		const other = device(server);
		await other.signIn(EMAIL, PASSWORD);
		await other.addTopic('backups');
		expect(names(session)).toEqual(['alerts']);
		await session.refreshVault();
		expect(names(session)).toEqual(['alerts', 'backups']);
	});

	test('fetching the vault again offline keeps the vault this device has and never throws', async () => {
		const server = new FakeWhspServer();
		let offline = false;
		const session = new Session({
			api: new ApiClient((input, init) =>
				offline ? Promise.reject(new TypeError('offline')) : server.fetch(input, init)
			),
			remembered: memoryEmailMemory(),
			iterations: 1000,
			now: () => clock++
		});
		await session.signUp(EMAIL, PASSWORD, null);
		await session.addTopic('alerts');
		offline = true;
		await expect(session.refreshVault()).resolves.toBeUndefined();
		expect(names(session)).toEqual(['alerts']);
		expect(session.status).toBe('unlocked');
	});

	test('a vault fetched again during a save never puts back the vault from before it', async () => {
		const server = new FakeWhspServer();
		// The next vault read is answered as it stood when asked, but held until a vault save has gone through: without the queue
		// the stale answer always lands last. With it, the save waits for the read, so the read goes on its own after a while.
		let slowRead = false;
		let saved: () => void = () => undefined;
		const fetch: Fetch = async (input, init) => {
			const vault = input.endsWith('/v1/account/vault');
			if (vault && init?.method === 'PUT') {
				const answer = await server.fetch(input, init);
				if (answer.ok) saved();
				return answer;
			}
			if (!slowRead || !vault || (init?.method ?? 'GET') !== 'GET') return server.fetch(input, init);
			slowRead = false;
			const answer = await server.fetch(input, init);
			await new Promise<void>((resolve) => {
				saved = resolve;
				setTimeout(resolve, 200);
			});
			return answer;
		};
		const session = new Session({
			api: new ApiClient(fetch),
			remembered: memoryEmailMemory(),
			iterations: 1000,
			now: () => clock++
		});
		await session.signUp(EMAIL, PASSWORD, null);
		const other = device(server);
		await other.signIn(EMAIL, PASSWORD);
		await other.addTopic('backups');
		slowRead = true;
		await Promise.all([session.refreshVault(), session.addTopic('alerts')]);
		expect(names(session).sort()).toEqual(['alerts', 'backups']);
	});

	test('a vault answer older than the vault held is never taken', async () => {
		const server = new FakeWhspServer();
		// The next vault read is answered with a copy taken before a save: an answer held up on its way.
		let stale: Response | null = null;
		let serveStale = false;
		const fetch: Fetch = async (input, init) => {
			const read = input.endsWith('/v1/account/vault') && (init?.method ?? 'GET') === 'GET';
			if (read && serveStale && stale !== null) {
				serveStale = false;
				return stale;
			}
			return server.fetch(input, init);
		};
		const session = new Session({
			api: new ApiClient(fetch),
			remembered: memoryEmailMemory(),
			iterations: 1000,
			now: () => clock++
		});
		await session.signUp(EMAIL, PASSWORD, null);
		stale = await server.fetch('/v1/account/vault', {
			headers: { authorization: `Bearer ${session.liveToken ?? ''}` }
		});
		await session.addTopic('alerts');
		serveStale = true;
		await session.refreshVault();
		expect(names(session)).toEqual(['alerts']);
	});
});

describe('topics the server lost', () => {
	/** Unregisters [name] on the server only, as an old client or a lost registration leaves it: the vault still holds it. */
	async function orphan(server: FakeWhspServer, session: Session, name: string): Promise<string> {
		const id = idOf(session, name);
		const response = await server.fetch(`/v1/account/topics/${id}`, {
			method: 'DELETE',
			headers: { authorization: `Bearer ${session.liveToken ?? ''}` }
		});
		expect(response.status).toBe(204);
		return id;
	}

	function idOf(session: Session, name: string): string {
		return session.vault?.topics.find((t) => t.name === name)?.topic_id ?? '';
	}

	/** The ids of the topics the server holds for the account. */
	async function carried(server: FakeWhspServer, session: Session): Promise<string[]> {
		const listed = await new ApiClient(server.fetch).topics(session.liveToken ?? '');
		return listed.map((t) => t.topic_id);
	}

	/** Every check of the topics, and what it named, has run: a check names suspects, whose webhooks start another check. */
	async function settled(session: Session): Promise<void> {
		for (let i = 0; i < 2; i++) {
			await session.topicsChecked;
			await session.suspectsChecked;
		}
	}

	function registrations(server: FakeWhspServer, id: string): number {
		return server.calls.filter((c) => c === `PUT /v1/account/topics/${id}`).length;
	}

	test('a sealed topic the server lost is registered again as the topics are checked', async () => {
		const { server, session } = await signedUp();
		await session.addTopic('alerts');
		await session.addTopic('backups');
		const id = await orphan(server, session, 'alerts');
		await session.checkTopics();
		await settled(session);
		expect(await carried(server, session)).toContain(id);
		expect(session.goneTopics.size).toBe(0);
	});

	test("a topic the server won't take back is named gone and leaves with it", async () => {
		const { server, session } = await signedUp();
		await session.addTopic('alerts');
		await session.addTopic('backups');
		const id = await orphan(server, session, 'alerts');
		// The account is at its cap without it.
		server.topicLimit = 1;
		await session.checkTopics();
		await settled(session);
		expect([...session.goneTopics]).toEqual([id]);

		// Nothing is kept: signing in again finds it again.
		const again = device(server);
		await again.signIn(EMAIL, PASSWORD);
		await settled(again);
		expect([...again.goneTopics]).toEqual([id]);

		await session.deleteTopic(id);
		expect(session.goneTopics.size).toBe(0);
	});

	test('a topic deleted on another device is never registered again nor named gone', async () => {
		const { server, session } = await signedUp();
		await session.addTopic('alerts');
		const id = idOf(session, 'alerts');
		const other = device(server);
		await other.signIn(EMAIL, PASSWORD);
		await other.deleteTopic(id);
		// This vault still has it: the check misses it, and the inbox hears its `topic_removed`.
		await session.checkTopics();
		session.topicsSuspected([id]);
		await settled(session);
		expect(registrations(server, id)).toBe(1);
		expect(await carried(server, session)).toEqual([]);
		expect(session.goneTopics.size).toBe(0);
		expect(names(session)).toEqual([]);
	});

	test('a topic deleted on another device is never registered again when the vault fetch fails', async () => {
		const server = new FakeWhspServer();
		let vaultFails = false;
		const session = new Session({
			api: new ApiClient((input, init) =>
				vaultFails && input.endsWith('/v1/account/vault') && (init?.method ?? 'GET') === 'GET'
					? Promise.reject(new TypeError('offline'))
					: server.fetch(input, init)
			),
			remembered: memoryEmailMemory(),
			iterations: 1000,
			now: () => clock++
		});
		await session.signUp(EMAIL, PASSWORD, null);
		await session.addTopic('alerts');
		const id = idOf(session, 'alerts');
		const other = device(server);
		await other.signIn(EMAIL, PASSWORD);
		await other.deleteTopic(id);
		vaultFails = true;
		session.topicsSuspected([id]);
		await settled(session);
		expect(await carried(server, session)).toEqual([]);
	});

	test('a topic this device deleted costs no vault fetch when its removal comes back', async () => {
		const { server, session } = await signedUp();
		await session.addTopic('alerts');
		const id = idOf(session, 'alerts');
		await session.deleteTopic(id);
		const reads = server.calls.filter((c) => c === 'GET /v1/account/vault').length;
		session.topicsSuspected([id]);
		await session.suspectsChecked;
		expect(server.calls.filter((c) => c === 'GET /v1/account/vault')).toHaveLength(reads);
	});

	test('a topic added elsewhere while the list is on its way is registered once', async () => {
		const server = new FakeWhspServer();
		// The account's topics are listed as they stood when asked, but answered only after another device added one.
		let hold: (() => Promise<void>) | null = null;
		const fetch: Fetch = async (input, init) => {
			if (hold !== null && input.endsWith('/v1/account/topics') && (init?.method ?? 'GET') === 'GET') {
				const answer = await server.fetch(input, init);
				const run = hold;
				hold = null;
				await run();
				return answer;
			}
			return server.fetch(input, init);
		};
		const session = new Session({
			api: new ApiClient(fetch),
			remembered: memoryEmailMemory(),
			iterations: 1000,
			now: () => clock++
		});
		await session.signUp(EMAIL, PASSWORD, null);
		await session.topicsChecked;
		hold = async () => {
			const other = device(server);
			await other.signIn(EMAIL, PASSWORD);
			await other.addTopic('backups');
			await session.refreshVault();
		};
		await session.checkTopics();
		await settled(session);
		expect(names(session)).toEqual(['backups']);
		expect(registrations(server, idOf(session, 'backups'))).toBe(1);
		expect(session.goneTopics.size).toBe(0);
	});

	test('a webhook topic the server lacks is sent again and never named gone', async () => {
		const { server, session } = await signedUp();
		await session.addTopic('hook', 'webhook');
		const id = await orphan(server, session, 'hook');
		session.topicsSuspected([id]);
		await settled(session);
		expect(session.goneTopics.size).toBe(0);
		expect(registrations(server, id)).toBe(2);
	});

	test('a list or a vault fetch that fails changes nothing', async () => {
		const server = new FakeWhspServer();
		let offline = false;
		const session = new Session({
			api: new ApiClient((input, init) =>
				offline ? Promise.reject(new TypeError('offline')) : server.fetch(input, init)
			),
			remembered: memoryEmailMemory(),
			iterations: 1000,
			now: () => clock++
		});
		await session.signUp(EMAIL, PASSWORD, null);
		await session.addTopic('alerts');
		const id = await orphan(server, session, 'alerts');
		offline = true;
		await session.checkTopics();
		session.topicsSuspected([id]);
		await settled(session);
		expect(session.goneTopics.size).toBe(0);
		expect(registrations(server, id)).toBe(1);
		expect(session.status).toBe('unlocked');
	});

	test('topics named together make one vault fetch', async () => {
		const { server, session } = await signedUp();
		await session.addTopic('alerts');
		await session.addTopic('backups');
		const one = await orphan(server, session, 'alerts');
		const two = await orphan(server, session, 'backups');
		const reads = server.calls.filter((c) => c === 'GET /v1/account/vault').length;
		session.topicsSuspected([one, two]);
		await session.suspectsChecked;
		expect(server.calls.filter((c) => c === 'GET /v1/account/vault')).toHaveLength(reads + 1);
		expect((await carried(server, session)).sort()).toEqual([one, two].sort());
	});

	test('a send the server answers unknown_topic registers its topic again for the next', async () => {
		const { server, session } = await signedUp();
		await session.addTopic('alerts');
		const id = await orphan(server, session, 'alerts');
		await expect(session.publish(id, { body: 'hello' }, 3600)).rejects.toMatchObject({ code: 'unknown_topic' });
		await session.suspectsChecked;
		await session.publish(id, { body: 'hello again' }, 3600);
		expect(session.goneTopics.size).toBe(0);
	});

	test('signing out forgets what was gone and drops an answer that comes after it', async () => {
		const server = new FakeWhspServer();
		// Signed in again, the account's topics can't be listed: only what was kept could name one gone.
		let listFails = false;
		const session = new Session({
			api: new ApiClient((input, init) =>
				listFails && input.endsWith('/v1/account/topics')
					? Promise.reject(new TypeError('offline'))
					: server.fetch(input, init)
			),
			remembered: memoryEmailMemory(),
			iterations: 1000,
			now: () => clock++
		});
		await session.signUp(EMAIL, PASSWORD, null);
		await session.addTopic('alerts');
		const id = await orphan(server, session, 'alerts');
		server.topicLimit = 0;
		await session.checkTopics();
		await settled(session);
		expect(session.goneTopics.size).toBe(1);
		session.topicsSuspected([id]);
		const out = session.signOut();
		await session.suspectsChecked;
		await out;
		expect(session.goneTopics.size).toBe(0);
		listFails = true;
		await session.signIn(EMAIL, PASSWORD);
		await settled(session);
		expect(session.goneTopics.size).toBe(0);
	});
});

describe('topic registration', () => {
	/** What a script given the publish key does: seal a message to it and post it to the relay. */
	async function publish(server: FakeWhspServer, publicKey: string, topicId: string): Promise<number> {
		const ciphertext = await seal(publicKey, { body: 'backup finished' });
		const response = await server.fetch(`/v1/topics/${topicId}`, {
			method: 'POST',
			body: JSON.stringify({ version: 1, ciphertext })
		});
		return response.status;
	}

	test('a topic is registered to the account before it goes in the vault', async () => {
		const { server, session } = await signedUp();
		await session.addTopic('alerts');
		const id = session.vault?.topics[0]?.topic_id ?? '';
		expect(server.topics.get(id)).toBe('acct_1');
		const register = server.calls.indexOf(`PUT /v1/account/topics/${id}`);
		expect(register).toBeGreaterThan(-1);
		expect(register).toBeLessThan(server.calls.lastIndexOf('PUT /v1/account/vault'));
	});

	test('a topic made in the browser can be published to with its key', async () => {
		const { server, session } = await signedUp();
		await session.addTopic('alerts');
		const topic = session.vault?.topics[0];
		expect(await publish(server, topic?.public_key ?? '', topic?.topic_id ?? '')).toBe(202);
	});

	test('a deleted topic leaves the vault before it is unregistered and takes no more messages', async () => {
		const { server, session } = await signedUp();
		await session.addTopic('alerts');
		const topic = session.vault?.topics[0];
		const id = topic?.topic_id ?? '';
		await session.deleteTopic(id);
		expect(names(session)).toEqual([]);
		expect(server.topics.has(id)).toBe(false);
		expect(server.calls.indexOf(`DELETE /v1/account/topics/${id}`)).toBeGreaterThan(
			server.calls.lastIndexOf('PUT /v1/account/vault')
		);
		expect(await publish(server, topic?.public_key ?? '', id)).toBe(404);
	});

	test('a name the vault refuses never reaches the server', async () => {
		const { server, session } = await signedUp();
		expect(await refusal(session.addTopic('  '))).toMatchObject({ name: 'VaultEditError', problem: 'blank' });
		expect(server.calls.filter((c) => c.startsWith('PUT /v1/account/topics/'))).toEqual([]);
	});

	test('a topic whose name another device took meanwhile gives its id back', async () => {
		const { server, session } = await signedUp();
		const other = device(server);
		await other.signIn(EMAIL, PASSWORD);
		await other.addTopic('Alerts');
		const error = await refusal(session.addTopic('alerts'));
		expect(error).toMatchObject({ name: 'VaultEditError', problem: 'taken' });
		expect([...server.topics.keys()]).toEqual([other.vault?.topics[0]?.topic_id]);
	});

	test('an account at its topic limit is refused with topic_limit and nothing is saved', async () => {
		const { server, session } = await signedUp();
		server.topicLimit = 0;
		const revision = server.accounts.get(EMAIL)?.vault.revision;
		expect(((await refusal(session.addTopic('alerts'))) as ApiError).code).toBe('topic_limit');
		expect(names(session)).toEqual([]);
		expect(server.accounts.get(EMAIL)?.vault.revision).toBe(revision);
	});

	test('a topic another device already unregistered still deletes', async () => {
		const { server, session } = await signedUp();
		await session.addTopic('alerts');
		const id = session.vault?.topics[0]?.topic_id ?? '';
		server.topics.delete(id);
		await session.deleteTopic(id);
		expect(names(session)).toEqual([]);
		expect(session.status).toBe('unlocked');
	});
});

describe('webhook topics', () => {
	test('a webhook topic is saved with its token first then registered with it', async () => {
		const { server, session } = await signedUp();
		server.calls.length = 0;
		await session.addTopic('front door', 'webhook');
		const topic = session.vault?.topics[0];
		expect(topic?.kind).toBe('webhook');
		expect(topic?.webhook_token).toMatch(/^whsp_hook_[A-Za-z0-9_-]{43}$/);
		expect(server.webhooks.get(topic?.topic_id ?? '')).toBe(topic?.webhook_token);
		expect(server.calls).toEqual(['PUT /v1/account/vault', `PUT /v1/account/topics/${topic?.topic_id ?? ''}`]);
		const other = device(server);
		await other.signIn(EMAIL, PASSWORD);
		expect(other.vault?.topics[0]?.webhook_token).toBe(topic?.webhook_token);
	});

	test('a webhook topic whose registration fails keeps its url and the next unlock registers it', async () => {
		const { server, session } = await signedUp();
		server.failingTokenSets = 1;
		expect(await refusal(session.addTopic('front door', 'webhook'))).toMatchObject({ status: 503 });
		const topic = session.vault?.topics[0];
		expect(topic?.webhook_token).toBeTruthy();
		expect(server.topics.size).toBe(0);
		const other = device(server);
		await other.signIn(EMAIL, PASSWORD);
		await other.topicsChecked;
		expect(server.webhooks.get(topic?.topic_id ?? '')).toBe(topic?.webhook_token);
		expect(await session.publish(topic?.topic_id ?? '', { body: 'opened' }, 3_600)).toHaveProperty('id');
	});

	test('a webhook topic refused for an outdated client keeps its url and the next load registers it', async () => {
		const { server, session } = await signedUp();
		server.outdatedTokenSets = 1;
		expect(await refusal(session.addTopic('front door', 'webhook'))).toMatchObject({
			status: 426,
			code: 'update_required'
		});
		const topic = session.vault?.topics[0];
		expect(topic?.webhook_token).toBeTruthy();
		expect(server.calls.some((call) => call.startsWith('DELETE '))).toBe(false);
		await session.checkTopics();
		expect(server.webhooks.get(topic?.topic_id ?? '')).toBe(topic?.webhook_token);
	});

	test('a webhook topic the server refuses leaves the vault and the server again', async () => {
		const { server, session } = await signedUp();
		server.topicLimit = 0;
		server.calls.length = 0;
		expect(await refusal(session.addTopic('front door', 'webhook'))).toMatchObject({ code: 'topic_limit' });
		expect(session.vault?.topics).toEqual([]);
		const id = /^PUT \/v1\/account\/topics\/(.+)$/.exec(server.calls[1] ?? '')?.[1] ?? '';
		expect(server.calls).toEqual([
			'PUT /v1/account/vault',
			`PUT /v1/account/topics/${id}`,
			'PUT /v1/account/vault',
			`DELETE /v1/account/topics/${id}`
		]);
		const other = device(server);
		await other.signIn(EMAIL, PASSWORD);
		expect(other.vault?.topics).toEqual([]);
	});

	test('a sealed topic is written as core writes it with no kind and no token', async () => {
		const { server, session } = await signedUp();
		await session.addTopic('backups');
		const [topic] = session.vault?.topics ?? [];
		expect(topic).not.toHaveProperty('kind');
		expect(topic).not.toHaveProperty('webhook_token');
		expect(topic && topicKind(topic)).toBe('sealed');
		expect(server.webhooks.size).toBe(0);
	});

	test('a new url is saved first then replaces the old one which stops working', async () => {
		const { server, session } = await signedUp();
		await session.addTopic('front door', 'webhook');
		const id = session.vault?.topics[0]?.topic_id ?? '';
		const old = session.vault?.topics[0]?.webhook_token ?? '';
		server.calls.length = 0;
		await session.rotateWebhookToken(id);
		const fresh = session.vault?.topics[0]?.webhook_token ?? '';
		expect(fresh).not.toBe(old);
		expect(server.webhooks.get(id)).toBe(fresh);
		expect(server.calls).toEqual(['PUT /v1/account/vault', `POST /v1/account/topics/${id}/webhook-token`]);
		const api = new ApiClient(server.fetch);
		expect(await refusal(api.publishWebhook(old, { body: 'hi' }))).toMatchObject({ code: 'unknown_topic' });
	});

	test('a new url the server never heard of keeps the old one working until the next unlock sends it', async () => {
		const { server, session } = await signedUp();
		await session.addTopic('front door', 'webhook');
		const id = session.vault?.topics[0]?.topic_id ?? '';
		const old = session.vault?.topics[0]?.webhook_token ?? '';
		server.failingTokenSets = 1;
		const unsent = await refusal(session.rotateWebhookToken(id));
		expect(unsent).toBeInstanceOf(WebhookUrlUnsentError);
		expect(unsent).toMatchObject({ topicId: id, cause: { status: 503 } });
		const fresh = session.vault?.topics[0]?.webhook_token ?? '';
		expect(fresh).not.toBe(old);
		expect(server.webhooks.get(id)).toBe(old);
		const other = device(server);
		await other.signIn(EMAIL, PASSWORD);
		await other.topicsChecked;
		expect(server.webhooks.get(id)).toBe(fresh);
	});

	test('a new url the server never heard of is sent when the topics next load', async () => {
		const { server, session } = await signedUp();
		await session.addTopic('front door', 'webhook');
		const id = session.vault?.topics[0]?.topic_id ?? '';
		server.failingTokenSets = 1;
		expect(await refusal(session.rotateWebhookToken(id))).toBeInstanceOf(WebhookUrlUnsentError);
		await session.checkTopics();
		expect(server.webhooks.get(id)).toBe(session.vault?.topics[0]?.webhook_token);
	});

	test('a webhook topic whose registration failed is registered when the topics next load', async () => {
		const { server, session } = await signedUp();
		server.failingTokenSets = 1;
		expect(await refusal(session.addTopic('front door', 'webhook'))).toMatchObject({ status: 503 });
		const topic = session.vault?.topics[0];
		await session.checkTopics();
		expect(server.webhooks.get(topic?.topic_id ?? '')).toBe(topic?.webhook_token);
	});

	test('a load of the topics while a check runs joins it instead of starting another', async () => {
		const { server, session } = await signedUp();
		await session.addTopic('front door', 'webhook');
		server.calls.length = 0;
		await Promise.all([session.checkTopics(), session.checkTopics()]);
		expect(server.calls).toEqual(['GET /v1/account/topics']);
	});

	test('an unlock whose vault matches the server sends no token', async () => {
		const { server, session } = await signedUp();
		await session.addTopic('front door', 'webhook');
		const other = device(server);
		server.calls.length = 0;
		await other.signIn(EMAIL, PASSWORD);
		await other.topicsChecked;
		expect(server.calls).toEqual(['POST /v1/auth/login', 'GET /v1/account/topics']);
	});

	test('a token sent after another device saved the vault is read again and never puts back a replaced url', async () => {
		const { server, session } = await signedUp();
		await session.addTopic('front door', 'webhook');
		const id = session.vault?.topics[0]?.topic_id ?? '';
		const other = device(server);
		await other.signIn(EMAIL, PASSWORD);
		// Between this device's save and its call, the other device makes a new url of its own.
		server.beforeTokenSet = () => other.rotateWebhookToken(id);
		await session.rotateWebhookToken(id);
		const theirs = other.vault?.topics[0]?.webhook_token;
		expect(server.webhooks.get(id)).toBe(theirs);
		expect(session.vault?.topics[0]?.webhook_token).toBe(theirs);
	});

	test('a sealed topic has no url to replace', async () => {
		const { server, session } = await signedUp();
		await session.addTopic('backups');
		const id = session.vault?.topics[0]?.topic_id ?? '';
		server.calls.length = 0;
		await session.rotateWebhookToken(id);
		expect(session.vault?.topics[0]).not.toHaveProperty('webhook_token');
		expect(server.calls).toEqual([]);
	});

	test('the browser sends to a webhook topic by posting its json to the url', async () => {
		const { server, session } = await signedUp();
		await session.addTopic('front door', 'webhook');
		const topic = session.vault?.topics[0];
		const receipt = await session.publish(topic?.topic_id ?? '', { title: 'Door', body: 'opened', priority: 4 }, 3_600);
		expect(Object.keys(receipt).sort()).toEqual(['expires_at_ms', 'id']);
		expect(server.messages.get(receipt.id)?.ciphertext).toBe('sealed-by-the-server');
		expect(server.published[0]).toEqual({ title: 'Door', body: 'opened', priority: 4, ttl_seconds: 3_600 });
		expect(server.calls).toContain(`POST /v1/hook/${topic?.webhook_token ?? ''}`);
	});

	test('a test to a url replaced on another device says the url stopped and shows the new one', async () => {
		const { server, session } = await signedUp();
		await session.addTopic('front door', 'webhook');
		const id = session.vault?.topics[0]?.topic_id ?? '';
		const other = device(server);
		await other.signIn(EMAIL, PASSWORD);
		await other.rotateWebhookToken(id);
		await expect(session.publish(id, { body: 'opened' }, 3_600)).rejects.toBeInstanceOf(WebhookUrlStoppedError);
		expect(session.vault?.topics[0]?.webhook_token).toBe(server.webhooks.get(id));
		const receipt = await session.publish(id, { body: 'opened' }, 3_600);
		expect(server.messages.get(receipt.id)?.topic_id).toBe(id);
	});

	test('a webhook topic with no url in the vault says so instead of posting', async () => {
		const { server, session } = await signedUp();
		await session.addTopic('front door', 'webhook');
		const id = session.vault?.topics[0]?.topic_id ?? '';
		// Another client saved the topic with no token, as a save that lost it would.
		await (
			await newerClient(server)
		).write((vault) => ({
			...vault,
			topics: (vault.topics as VaultJson[]).map((topic) => ({ ...topic, webhook_token: null }))
		}));
		const other = device(server);
		await other.signIn(EMAIL, PASSWORD);
		await expect(other.publish(id, { body: 'opened' }, 3_600)).rejects.toBeInstanceOf(WebhookUrlMissingError);
		expect(server.published).toEqual([]);
	});
});

describe('cli pairing', () => {
	/** What `whsp login` does before it prints the link: a key pair of its own, and a pairing for its public half. */
	async function cliLogin(server: FakeWhspServer): Promise<{ cli: PairingKeyPair; pairingId: string; code: string }> {
		const cli = await generatePairingKeyPair();
		const started = server.startPairing(cli.publicKey);
		return { cli, pairingId: started.pairing_id, code: started.user_code };
	}

	/** The CLI's next poll: the sealed bundle, once. */
	async function collect(server: FakeWhspServer, pairingId: string, code: string): Promise<string | undefined> {
		const query = new URLSearchParams({ pairing_id: pairingId, code }).toString();
		const response = await server.fetch(`/v1/auth/device/poll?${query}`);
		const body = (await response.json()) as { sealed_bundle?: string };
		return body.sealed_bundle;
	}

	test('the lookup shows the key the cli gave the server', async () => {
		const { server, session } = await signedUp();
		const { cli, code } = await cliLogin(server);
		const lookup = await session.lookupPairing(code.toLowerCase());
		expect(lookup).toMatchObject({ user_code: code, cli_public_key: cli.publicKey });
		expect(lookup.status).toBe('pending');
	});

	test('an approval hands the cli this account and a vault key that opens it', async () => {
		const { server, session } = await signedUp();
		await session.addTopic('alerts');
		const { cli, pairingId, code } = await cliLogin(server);
		await session.approvePairing(code, cli.publicKey);

		const sealed = await collect(server, pairingId, code);
		const bundle = await openDeviceBundle(cli.privateKey, code, sealed ?? '');
		expect(bundle).toMatchObject({ account_id: 'acct_1', email: EMAIL });
		const record = await new ApiClient(server.fetch).vault(bundle.token);
		const vault = await decryptVault(decodeKeyBase64Url(bundle.vault_data_key), record.encrypted_vault);
		expect(vault.topics.map((t) => t.name)).toEqual(['alerts']);
		expect(await collect(server, pairingId, code)).toBeUndefined();
	});

	test('the cli gets a token of its own and the browser keeps its session', async () => {
		const { server, session } = await signedUp();
		const { cli, pairingId, code } = await cliLogin(server);
		await session.approvePairing(code, cli.publicKey);
		const bundle = await openDeviceBundle(cli.privateKey, code, (await collect(server, pairingId, code)) ?? '');
		await session.addTopic('still here');
		expect(names(session)).toEqual(['still here']);
		expect(server.tokens.get(bundle.token)).toBe('acct_1');
		expect(server.tokens.size).toBe(2);
	});

	test('a key the server does not hold seals nothing and sends nothing', async () => {
		const { server, session } = await signedUp();
		const { code } = await cliLogin(server);
		const impostor = await generatePairingKeyPair();
		const error = await refusal(session.approvePairing(code, impostor.publicKey));
		expect(error).toMatchObject({ name: 'PairingKeyMismatchError' });
		expect(server.calls).not.toContain('POST /v1/auth/device/approve');
		expect(server.pairings.get(code)?.sealedBundle).toBeNull();
	});

	test('a pairing approved in another tab is refused with pairing_taken', async () => {
		const { server, session } = await signedUp();
		const { cli, code } = await cliLogin(server);
		const other = device(server);
		await other.signIn(EMAIL, PASSWORD);
		await other.approvePairing(code, cli.publicKey);
		const error = await refusal(session.approvePairing(code, cli.publicKey));
		expect((error as ApiError).code).toBe('pairing_taken');
		expect(session.status).toBe('unlocked');
	});

	test('an expired code is refused with not_found and its minted token is revoked', async () => {
		const { server, session } = await signedUp();
		const { cli, code } = await cliLogin(server);
		server.expirePairing(code);
		expect((await refusal(session.lookupPairing(code))) as ApiError).toMatchObject({ code: 'not_found' });
		expect((await refusal(session.approvePairing(code, cli.publicKey))) as ApiError).toMatchObject({
			code: 'not_found'
		});
	});

	test('a pairing that expires after the mint takes the cli token with it', async () => {
		const server = new FakeWhspServer();
		const { cli, code } = await cliLogin(server);
		const pairing = server.pairings.get(code);
		const session = device(server);
		await session.signUp(EMAIL, PASSWORD, null);
		// Another browser of the same account minted and stopped there.
		const other = device(server);
		await other.signIn(EMAIL, PASSWORD);
		const api = new ApiClient(server.fetch);
		const otherToken = [...server.tokens.keys()].at(-1) ?? '';
		const minted = await api.mintCliToken(otherToken, code);
		expect(pairing?.status).toBe('approving');
		server.expirePairing(code);
		expect(server.tokens.has(minted.cli_session_token)).toBe(false);
		expect((await refusal(session.approvePairing(code, cli.publicKey))) as ApiError).toMatchObject({
			code: 'not_found'
		});
	});

	test('an approval that never reached the server is sent again without minting again', async () => {
		const server = new FakeWhspServer();
		let unreachable = true;
		const flaky: Fetch = (input, init) => {
			if (unreachable && input.endsWith('/v1/auth/device/approve')) {
				unreachable = false;
				return Promise.reject(new TypeError('Failed to fetch'));
			}
			return server.fetch(input, init);
		};
		const session = new Session({ api: new ApiClient(flaky), remembered: memoryEmailMemory(), iterations: 1000 });
		await session.signUp(EMAIL, PASSWORD, null);
		const { cli, pairingId, code } = await cliLogin(server);

		expect(((await refusal(session.approvePairing(code, cli.publicKey))) as ApiError).code).toBe('unreachable');
		await session.approvePairing(code, cli.publicKey);
		expect(server.calls.filter((c) => c === 'POST /v1/auth/device/mint-token')).toHaveLength(1);
		const bundle = await openDeviceBundle(cli.privateKey, code, (await collect(server, pairingId, code)) ?? '');
		expect(bundle.email).toBe(EMAIL);
	});

	test('a revoked browser session locks instead of approving', async () => {
		const { server, session } = await signedUp();
		const { cli, code } = await cliLogin(server);
		server.revokeSessions(EMAIL);
		const error = await refusal(session.approvePairing(code, cli.publicKey));
		expect((error as ApiError).code).toBe('invalid_token');
		expect(session.status).toBe('locked');
		expect(server.pairings.get(code)?.status).toBe('pending');
	});
});

describe('fields a newer client wrote', () => {
	test('they survive an add a rename and a delete on the topics they belong to', async () => {
		const { server, session } = await signedUp();
		await session.addTopic('alerts');
		await session.addTopic('deploys');
		const [alerts, deploys] = session.vault?.topics.map((t) => t.topic_id) ?? [];
		const newer = await newerClient(server);
		await newer.write(withNewerFields);

		const other = device(server);
		await other.signIn(EMAIL, PASSWORD);
		await other.renameTopic(alerts ?? '', 'pager');
		await other.addTopic('ci');
		await other.deleteTopic(deploys ?? '');
		await other.setTopicMuted(alerts ?? '', true);

		const vault = await newer.read();
		expect(vault.theme).toBe('paper');
		expect((vault.topics as VaultJson[])[0]?.muted).toBe(true);
		expect(namesAndColors(vault)).toEqual([
			['pager', 'alerts'],
			['ci', undefined]
		]);
		expect(names(other)).toEqual(['pager', 'ci']);
	});

	test('a vault saved with its edit undone differs only in updated_at_ms', async () => {
		const { server, session } = await signedUp();
		await session.addTopic('alerts');
		const newer = await newerClient(server);
		await newer.write(withNewerFields);
		const before = await newer.text();
		const savedAt = (await newer.read()).updated_at_ms;

		const other = device(server);
		await other.signIn(EMAIL, PASSWORD);
		const id = other.vault?.topics[0]?.topic_id ?? '';
		await other.renameTopic(id, 'pager');
		await other.renameTopic(id, 'alerts');

		const after = await newer.read();
		expect(after.updated_at_ms).not.toBe(savedAt);
		expect(await newer.text()).toBe(
			before.replace(/"updated_at_ms":\d+/, `"updated_at_ms":${String(after.updated_at_ms)}`)
		);
	});

	test('a save that loses a race keeps the fields the winner wrote', async () => {
		const { server, session } = await signedUp();
		await session.addTopic('alerts');
		const newer = await newerClient(server);
		await newer.write(withNewerFields);

		const calls = server.calls.length;
		await session.addTopic('deploys');
		expect(server.calls.slice(calls).filter((c) => c.endsWith('/v1/account/vault'))).toEqual([
			'PUT /v1/account/vault',
			'GET /v1/account/vault',
			'PUT /v1/account/vault'
		]);

		const vault = await newer.read();
		expect(vault.theme).toBe('paper');
		expect(namesAndColors(vault)).toEqual([
			['alerts', 'alerts'],
			['deploys', undefined]
		]);
	});
});

describe('a vault a newer version wrote', () => {
	async function upgraded() {
		const { server, session } = await signedUp();
		await session.addTopic('alerts');
		await (await newerClient(server)).upgrade();
		return { server, session, id: session.vault?.topics[0]?.topic_id ?? '' };
	}

	test('signing in to it reloads the page for the current web and opens nothing', async () => {
		const { server } = await upgraded();
		let reloads = 0;
		const other = device(server, memoryEmailMemory(), undefined, () => ++reloads > 0);
		void other.signIn(EMAIL, PASSWORD);
		await vi.waitFor(() => {
			expect(reloads).toBe(1);
		});
		expect(other.status).toBe('signed-out');
		expect(other.vault).toBeNull();
	});

	test('a page that already reloaded for it says so and keeps no session', async () => {
		const { server } = await upgraded();
		const other = device(server, memoryEmailMemory(), undefined, () => false);
		expect(await refusal(other.signIn(EMAIL, PASSWORD))).toBeInstanceOf(NewerVaultError);
		expect(other.status).toBe('signed-out');
		expect(server.calls.at(-1)).toBe('POST /v1/auth/logout');
	});

	test('upgraded on another device during a save is refused and saves nothing', async () => {
		const { server, session, id } = await upgraded();
		const before = server.accounts.get(EMAIL)?.vault;
		expect(await refusal(session.renameTopic(id, 'pager'))).toBeInstanceOf(NewerVaultError);
		expect(server.accounts.get(EMAIL)?.vault).toEqual(before);
	});
});

describe('messages', () => {
	test('a message is sealed here and the relay gets only ciphertext with the priority and lifetime', async () => {
		const { server, session } = await signedUp();
		await session.addTopic('alerts');
		const topic = session.vault?.topics[0];
		if (topic === undefined) throw new Error('no topic');
		const stored = await session.publish(topic.topic_id, { title: 'Disk', body: 'nearly full', priority: 4 }, 3_600);
		expect(server.messages.get(stored.id)?.topic_id).toBe(topic.topic_id);
		const sent = server.published[0] ?? {};
		expect(Object.keys(sent).sort()).toEqual(['ciphertext', 'priority', 'ttl_seconds', 'version']);
		expect(sent).toMatchObject({ version: 1, priority: 4, ttl_seconds: 3_600 });
		expect(JSON.stringify(sent)).not.toContain('nearly full');
		const opened = await open(topic.private_key, topic.topic_id, String(sent.ciphertext));
		expect(opened).toMatchObject({ title: 'Disk', body: 'nearly full', priority: 4 });
		expect(opened.sent_at_ms).not.toBeNull();
	});

	test('a lifetime under an hour is refused with bad_ttl', async () => {
		const { session } = await signedUp();
		await session.addTopic('alerts');
		const id = session.vault?.topics[0]?.topic_id ?? '';
		expect(await refusal(session.publish(id, { body: 'hi' }, 60))).toMatchObject({ code: 'bad_ttl' });
	});

	test('deleting a message uses the session and a revoked token locks the app', async () => {
		const { server, session } = await signedUp();
		await session.addTopic('alerts');
		const id = session.vault?.topics[0]?.topic_id ?? '';
		const stored = await session.publish(id, { body: 'hi' }, 3_600);
		await session.deleteMessage(id, stored.id);
		expect(server.messages.size).toBe(0);
		expect(await refusal(session.deleteMessage(id, stored.id))).toMatchObject({ code: 'not_found' });

		server.revokeSessions(EMAIL);
		expect(await refusal(session.deleteMessage(id, stored.id))).toMatchObject({ code: 'invalid_token' });
		expect(session.status).toBe('locked');
		expect(session.expired).toBe(true);
	});

	test('the live connection ending the session locks it like a refused request', async () => {
		const { session } = await signedUp();
		expect(session.liveToken).not.toBeNull();
		session.sessionEnded();
		expect(session.status).toBe('locked');
		expect(session.expired).toBe(true);
		expect(session.liveToken).toBeNull();
	});
});

describe('devices', () => {
	const SUBSCRIPTION = { endpoint: 'https://fcm.googleapis.com/fcm/send/x', p256dh: 'key', auth: 'auth' };

	test('a browser registers its name sealed and the list opens it here', async () => {
		const { server, session } = await signedUp();
		await session.registerBrowser('browser-1', SUBSCRIPTION, 'Chrome on macOS');
		const sent = server.devices.get('browser-1')?.body ?? {};
		expect(sent).not.toHaveProperty('name');
		expect(JSON.stringify(sent)).not.toContain('Chrome');
		expect(await session.devices()).toMatchObject({
			devices: [{ id: 'browser-1', kind: 'browser', name: 'Chrome on macOS' }],
			max: 20
		});
	});

	test('a device without a name or with one that will not open is unnamed', async () => {
		const { server, session } = await signedUp();
		const accountId = session.accountId ?? '';
		server.addDevice(accountId, 'phone-1', 'android', null, 1);
		server.addDevice(accountId, 'phone-2', 'ios', 'bm90IGEgc2VhbGVkIG5hbWUgYXQgYWxs', 2);
		const list = await session.devices();
		expect(list.devices.map((d) => [d.id, d.kind, d.name])).toEqual([
			['phone-2', 'device', null],
			['phone-1', 'device', null]
		]);
	});

	test('no cap on the server is a null max', async () => {
		const { server, session } = await signedUp();
		server.deviceLimit = null;
		expect((await session.devices()).max).toBeNull();
	});

	test('removing another device signs it out and frees its place', async () => {
		const { server, session } = await signedUp();
		server.deviceLimit = 1;
		const accountId = session.accountId ?? '';
		server.addDevice(accountId, 'phone-1', 'android', null, 1);
		const otherToken = server.devices.get('phone-1')?.token ?? '';
		await expect(session.registerBrowser('browser-1', SUBSCRIPTION, 'Firefox on Linux')).rejects.toMatchObject({
			code: 'device_limit',
			limit: 1
		});
		await session.removeDevice('phone-1');
		expect(server.tokens.has(otherToken)).toBe(false);
		await session.registerBrowser('browser-1', SUBSCRIPTION, 'Firefox on Linux');
		expect((await session.devices()).devices.map((d) => d.id)).toEqual(['browser-1']);
		expect(session.status).toBe('unlocked');
	});
});
