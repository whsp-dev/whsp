/* eslint-disable svelte/prefer-svelte-reactivity -- The session works on plain sets of its own and hands the page fresh immutable
   copies through $state.raw, once per change; the rest never reach the page. */
import {
	ApiError,
	type ApiClient,
	type AuthSession,
	type PairingLookup,
	type RelayMessage,
	type WebhookReceipt
} from '$lib/api/client';
import {
	decryptVaultJson,
	deriveMasterKeys,
	deriveRecoveryKeys,
	encodeKeyBase64Url,
	encryptVaultJson,
	generateRecoveryKey,
	generateTopicKeyPair,
	generateVaultDataKey,
	newWebhookToken,
	normalizeEmail,
	normalizeUserCode,
	NewerVaultError,
	openDeviceName,
	readVault,
	seal,
	sealDeviceBundle,
	topicKind,
	sealDeviceName,
	unwrapVaultDataKey,
	vaultVersion,
	webhookTokenHash,
	wrapVaultDataKey,
	WhspProtocol,
	type Bytes,
	type NotificationInput,
	type TopicKeyPair,
	type TopicKind,
	type TopicVault,
	type VaultJson
} from '$lib/crypto';
import { PairingKeyMismatchError } from './pairing';
import {
	addTopic,
	removeTopic,
	renameTopic,
	setTopicMuted,
	setWebhookToken,
	VaultEditError,
	WebhookUrlMissingError,
	WebhookUrlStoppedError,
	WebhookUrlUnsentError
} from './vault';

// The signed-in account in the browser. The token and `vault_data_key` live only in this object's memory: never in localStorage,
// IndexedDB or a cookie (docs/ARCHITECTURE.md, Security model). A reload forgets them, and the app asks for the password again; only
// the email is remembered, so that screen can say whose vault it unlocks.

/** The refusals that keep a sealed topic off the account however often it's registered again (docs/PROTOCOL.md §4). */
const REGISTRATION_REFUSED: ReadonlySet<string> = new Set(['topic_limit', 'topic_taken', 'wrong_topic_kind']);

export type SessionStatus = 'signed-out' | 'locked' | 'unlocked';

/** Where the email is remembered between page loads. It holds nothing secret. */
export interface EmailMemory {
	get(): string | null;
	set(email: string): void;
	clear(): void;
}

export interface SessionOptions {
	api: ApiClient;
	remembered: EmailMemory;
	/** Deletes what this browser keeps for the account beyond the email (the inbox’s ciphertext cache, the push subscription and its kept keys): signing out. */
	forget?: () => Promise<void>;
	now?: () => number;
	/** PBKDF2 rounds. Only a test changes it, to run faster; the server can't tell, the account just needs the same number. */
	iterations?: number;
	/**
	 * Reloads the page for a vault newer than it knows (update.ts): true when it reloads, false when it won't (it already did once
	 * for this build), so the vault's [NewerVaultError] is shown instead. Never reloads unless given.
	 */
	reloadForUpdate?: () => boolean;
	/**
	 * Called with the token when the account's topics may stand differently against its plan: once a topic's registration or
	 * removal has been answered, and when a send is refused for the plan (`topic_disabled`, `topic_limit`). The app asks for the
	 * plan again then (limits.svelte.ts); never on other vault edits, which change nothing the plan counts.
	 */
	planChanged?: (token: string) => void;
}

/** What a recovery key opened (step one of recovery), kept until a new password is chosen. */
export interface RecoveryTicket {
	readonly email: string;
	readonly recoveryAuthKey: string;
	readonly vaultDataKey: Bytes;
	readonly encryptedVault: string;
}

/**
 * One of the account's devices as the account page shows it: its sealed name opened here (null when it has none, or one that
 * won't open), `device` for the app and `browser` for the web, and the server's times (docs/PROTOCOL.md §4, Devices).
 */
export interface DeviceEntry {
	id: string;
	kind: 'device' | 'browser';
	name: string | null;
	createdAtMs: number;
	registeredAtMs: number;
	expiresAtMs: number;
}

/** The account's devices, most recently active first, and the most it may register (null: no cap). */
export interface DeviceList {
	devices: DeviceEntry[];
	max: number | null;
}

/** A browser's push subscription, as `PushSubscription` gives it: where to push, and its two keys in Base64URL. */
export interface BrowserSubscription {
	endpoint: string;
	p256dh: string;
	auth: string;
}

/** How many times a save re-reads the vault after `409 vault_conflict` before it gives up. */
export const SAVE_ATTEMPTS = 5;

interface Secrets {
	accountId: string;
	email: string;
	token: string;
	vaultDataKey: Bytes;
	revision: number;
	/** The vault as read at [revision], every field kept: what edits change and saves write back. */
	vault: VaultJson;
}

/** A decrypted vault: its JSON, and the typed view read from it. */
interface OpenedVault {
	json: VaultJson;
	view: TopicVault;
}

/**
 * Opens [encryptedVault]; throws if it doesn't decrypt or isn't a vault, and a [NewerVaultError] for one a newer whsp saved, which
 * this page never opens: it reloads for the current web instead ([Session.reloadForUpdate]).
 */
async function openVault(vaultDataKey: Bytes, encryptedVault: string): Promise<OpenedVault> {
	const json = await decryptVaultJson(vaultDataKey, encryptedVault);
	const version = vaultVersion(json);
	if (version > WhspProtocol.VAULT_VERSION) throw new NewerVaultError(version);
	return { json, view: readVault(json) };
}

export class Session {
	status = $state<SessionStatus>('signed-out');
	/** The account's email: shown when locked, and what a sign-in starts from. */
	email = $state<string | null>(null);
	/**
	 * The decrypted vault while unlocked, as this version reads it; each save replaces it whole. For reading only: edits change the
	 * vault's JSON, which keeps the fields this view leaves out.
	 */
	vault = $state.raw<TopicVault | null>(null);
	/** Set when the server ended the session (the token was revoked, say by a recovery elsewhere), until the next sign-in. */
	expired = $state(false);
	/** Set once this tab deleted the account, until the next sign-in or sign-up, so sign-in can say it's done. */
	deleted = $state(false);

	/**
	 * The vault's sealed topics the server lost and won't take back (docs/PROTOCOL.md §3, Sync): registered again once a fresh vault
	 * still held them, and refused (the account's topic cap, an id another account holds). One registered or listed again, or that
	 * leaves the vault, leaves this too; a lock clears it.
	 */
	readonly goneTopics: ReadonlySet<string> = $derived.by(() => {
		const sealed = new Set((this.vault?.topics ?? []).filter((t) => topicKind(t) === 'sealed').map((t) => t.topic_id));
		return new Set([...this.#gone].filter((id) => sealed.has(id)));
	});
	#gone = $state.raw<ReadonlySet<string>>(new Set());
	/** Settles once the topics named as maybe gone so far have been checked against a fresh vault; never rejects. For tests. */
	suspectsChecked: Promise<void> = Promise.resolve();
	/** Topics named as maybe gone, waiting for a fresh vault to say ([topicsSuspected]); one confirmation runs at a time. */
	#suspects = new Set<string>();
	#confirming = false;

	/**
	 * Settles once the latest check (an unlock, a load of the topics) has listed the account's topics, handing the sealed ones it
	 * lacks to [topicsSuspected] and sending the server any webhook token the vault holds that it doesn't (#checkTopics); it never
	 * rejects. Nothing waits for it but tests.
	 */
	topicsChecked: Promise<void> = Promise.resolve();
	/** The check running now and the unlock it belongs to, so a load of the topics while it runs doesn't start a second. */
	#topicCheck: { secrets: Secrets; done: Promise<void> } | null = null;

	#secrets: Secrets | null = null;
	/**
	 * A bundle sealed for a pairing whose approval hasn't been answered yet. A CLI token is minted only once per pairing, so a retry
	 * after a lost answer sends this again instead of minting. It is ciphertext only the CLI's key opens.
	 */
	#sealedPairing: { code: string; cliPublicKey: string; sealed: string } | null = null;
	#saves: Promise<unknown> = Promise.resolve();
	readonly #api: ApiClient;
	readonly #remembered: EmailMemory;
	readonly #forget: () => Promise<void>;
	readonly #now: () => number;
	readonly #iterations: number;
	readonly #reloadForUpdate: () => boolean;
	readonly #planChanged: (token: string) => void;

	constructor(options: SessionOptions) {
		this.#api = options.api;
		this.#remembered = options.remembered;
		this.#forget = options.forget ?? (() => Promise.resolve());
		this.#now = options.now ?? Date.now;
		this.#iterations = options.iterations ?? WhspProtocol.PBKDF2_ITERATIONS;
		this.#reloadForUpdate = options.reloadForUpdate ?? (() => false);
		this.#planChanged = options.planChanged ?? (() => undefined);
		const email = this.#remembered.get();
		if (email !== null) {
			this.email = email;
			this.status = 'locked';
		}
	}

	/** Makes the account and its empty vault, signs in, and gives the recovery key, which the person must keep: it isn't stored. */
	async signUp(email: string, password: string, turnstileToken: string | null): Promise<string> {
		const master = await deriveMasterKeys(email, password, this.#iterations);
		const recoveryKey = generateRecoveryKey();
		const recovery = await deriveRecoveryKeys(recoveryKey);
		const vaultDataKey = generateVaultDataKey();
		const vault: VaultJson = { version: WhspProtocol.VAULT_VERSION, updated_at_ms: this.#now(), topics: [] };
		const response = await this.#api.signup({
			email: normalizeEmail(email),
			auth_key: master.authKey,
			recovery_auth_key: recovery.recoveryAuthKey,
			encrypted_vault: await encryptVaultJson(vaultDataKey, vault),
			password_wrapped_key: await wrapVaultDataKey(master.passwordUnlockKey, vaultDataKey, 'password'),
			recovery_wrapped_key: await wrapVaultDataKey(recovery.recoveryUnlockKey, vaultDataKey, 'recovery'),
			turnstile_token: turnstileToken
		});
		this.#open(response, vaultDataKey, { json: vault, view: readVault(vault) });
		return recoveryKey;
	}

	async signIn(email: string, password: string): Promise<void> {
		const master = await deriveMasterKeys(email, password, this.#iterations);
		const response = await this.#api.login(normalizeEmail(email), master.authKey);
		const opened = await this.#unlock(response, () =>
			unwrapVaultDataKey(master.passwordUnlockKey, response.vault.password_wrapped_key, 'password')
		);
		this.#open(response, opened.vaultDataKey, opened.vault);
	}

	/** Step one of recovery: proves [recoveryKey] to the server and opens the vault with it. Nothing changes yet. */
	async startRecovery(email: string, recoveryKey: string): Promise<RecoveryTicket> {
		const keys = await deriveRecoveryKeys(recoveryKey);
		const challenge = await this.#api.recoverChallenge(normalizeEmail(email), keys.recoveryAuthKey);
		const vaultDataKey = await unwrapVaultDataKey(
			keys.recoveryUnlockKey,
			challenge.vault.recovery_wrapped_key,
			'recovery'
		);
		await this.#openVault(vaultDataKey, challenge.vault.encrypted_vault);
		return {
			email: challenge.email,
			recoveryAuthKey: keys.recoveryAuthKey,
			vaultDataKey,
			encryptedVault: challenge.vault.encrypted_vault
		};
	}

	/**
	 * Step two: wraps the same `vault_data_key` under [newPassword] and a new recovery key, and has the server swap both verifiers
	 * and wrapped keys at once, ending every other session. Signs in, and gives the new recovery key; the old one stops working.
	 */
	async finishRecovery(ticket: RecoveryTicket, newPassword: string): Promise<string> {
		const master = await deriveMasterKeys(ticket.email, newPassword, this.#iterations);
		const recoveryKey = generateRecoveryKey();
		const recovery = await deriveRecoveryKeys(recoveryKey);
		const response = await this.#api.recoverComplete({
			email: ticket.email,
			recovery_auth_key: ticket.recoveryAuthKey,
			new_auth_key: master.authKey,
			new_recovery_auth_key: recovery.recoveryAuthKey,
			// The vault as the challenge gave it: the data key doesn't change, so neither does its ciphertext.
			encrypted_vault: ticket.encryptedVault,
			new_password_wrapped_key: await wrapVaultDataKey(master.passwordUnlockKey, ticket.vaultDataKey, 'password'),
			new_recovery_wrapped_key: await wrapVaultDataKey(recovery.recoveryUnlockKey, ticket.vaultDataKey, 'recovery')
		});
		const vaultDataKey = ticket.vaultDataKey.slice();
		this.#open(response, vaultDataKey, await this.#openVault(vaultDataKey, response.vault.encrypted_vault));
		return recoveryKey;
	}

	/** Forgets the keys and the email here, then revokes the token on the server. */
	async signOut(): Promise<void> {
		const token = this.#secrets?.token;
		this.#close('signed-out');
		this.#remembered.clear();
		this.email = null;
		await this.#forget().catch(() => undefined);
		if (token === undefined) return;
		try {
			await this.#api.logout(token);
		} catch {
			// The token is already gone from this page, which was the only place that had it; a server that can't be reached now
			// keeps a session nobody can use.
		}
	}

	/**
	 * Deletes the account for good once [password] proves it's still the person's: the server deletes everything it holds and
	 * signs out every device, and this tab forgets the keys, the email and the cache. A wrong password changes nothing.
	 */
	async deleteAccount(password: string): Promise<void> {
		const secrets = this.#requireOpen();
		const master = await deriveMasterKeys(secrets.email, password, this.#iterations);
		try {
			await this.#api.deleteAccount(secrets.token, master.authKey);
		} catch (error) {
			this.#refused(error);
			throw error;
		}
		this.#close('signed-out');
		this.#remembered.clear();
		this.email = null;
		this.expired = false;
		this.deleted = true;
		await this.#forget().catch(() => undefined);
	}

	/** From the lock screen: forget the remembered email, to sign in as someone else. */
	forgetEmail(): void {
		void this.#forget().catch(() => undefined);
		this.#remembered.clear();
		this.email = null;
		this.expired = false;
		if (this.status === 'locked') this.status = 'signed-out';
	}

	/**
	 * Makes a topic's keys here, registers its id to the account, then saves it into the vault (docs/PROTOCOL.md §4): registered
	 * first, so every sealed topic in a vault is one the relay carries. A [kind] `webhook` topic goes the other way: its token is
	 * made here and saved with it first, then the topic is registered with that token and its public key, which the server seals
	 * its messages with, so a call that fails never loses the URL every device shows.
	 */
	async addTopic(name: string, kind: TopicKind = 'sealed'): Promise<void> {
		// The keys are made once, before the save, so a retry after a conflict adds the same topic.
		const keys = await generateTopicKeyPair();
		const secrets = this.#requireOpen();
		// A name the vault would refuse is refused before the server hears of the topic.
		addTopic(secrets.vault, name, keys, this.#now());
		if (kind === 'webhook') {
			await this.#addWebhookTopic(name, keys);
			return;
		}
		try {
			await this.#api.registerTopic(secrets.token, keys.topicId);
		} catch (error) {
			this.#refused(error);
			throw error;
		}
		this.#planChanged(secrets.token);
		try {
			await this.#edit((vault) => addTopic(vault, name, keys, this.#now()));
		} catch (error) {
			// Refused outright (a name another device took meanwhile, a vault that kept changing): the topic never reached the vault,
			// so its id goes back. Without an answer the save may have landed, and the id stays registered.
			if (error instanceof VaultEditError || (error instanceof ApiError && error.status >= 400 && error.status < 500))
				await this.#api.unregisterTopic(secrets.token, keys.topicId).catch(() => undefined);
			throw error;
		}
	}

	async #addWebhookTopic(name: string, keys: TopicKeyPair): Promise<void> {
		const token = newWebhookToken();
		await this.#edit((vault) => addTopic(vault, name, keys, this.#now(), { kind: 'webhook', token }));
		try {
			await this.#sendWebhookToken(keys.topicId, 'register');
			const secrets = this.#secrets;
			if (secrets !== null) this.#planChanged(secrets.token);
		} catch (error) {
			// Refused outright (the topic cap, say): it leaves the vault again, and its id the server, should an earlier attempt have
			// reached it. Otherwise it stays, and the next unlock or load of the topics registers it: without an answer, on a refused
			// session, on a vault that kept changing through every retry, and on a client too old for the server, none of which
			// refuses the topic itself. The same rule as the app's and the CLI's.
			if (isTopicRefusal(error)) {
				await this.#edit((vault) => removeTopic(vault, keys.topicId)).catch(() => undefined);
				const secrets = this.#secrets;
				if (secrets !== null) await this.#api.unregisterTopic(secrets.token, keys.topicId).catch(() => undefined);
			}
			throw error;
		}
	}

	async renameTopic(topicId: string, name: string): Promise<void> {
		await this.#edit((vault) => renameTopic(vault, topicId, name));
	}

	/** Mutes or unmutes a topic: a preference kept in the vault, which the server never sees. */
	async setTopicMuted(topicId: string, muted: boolean): Promise<void> {
		await this.#edit((vault) => setTopicMuted(vault, topicId, muted));
	}

	/**
	 * A new URL for webhook topic [topicId]: a new token is made here and saved in the vault, then the server takes it and the old
	 * one stops at once. Should that call fail, the old URL keeps working until the next load of the topics sends the new one.
	 */
	async rotateWebhookToken(topicId: string): Promise<void> {
		const token = newWebhookToken();
		await this.#edit((vault) => setWebhookToken(vault, topicId, token));
		try {
			await this.#sendWebhookToken(topicId, 'set');
		} catch (error) {
			// A refused session has locked the app, which says so itself; anything else leaves the new URL saved but not yet live.
			if (error instanceof ApiError && error.code === 'invalid_token') throw error;
			throw new WebhookUrlUnsentError(topicId, error);
		}
	}

	/** Removes the topic from the vault, then unregisters it, which deletes its stored messages; in that order (§4). */
	async deleteTopic(topicId: string): Promise<void> {
		await this.#edit((vault) => removeTopic(vault, topicId));
		const secrets = this.#secrets;
		if (secrets === null) return;
		try {
			await this.#api.unregisterTopic(secrets.token, topicId);
		} catch (error) {
			// The topic is out of the vault, which is what the person asked for. One already unregistered (by another device) is fine;
			// one that couldn't be leaves only its id on the server, whose messages expire in their time.
			this.#refused(error);
		}
		// A topic gone can bring a paused one back.
		if (this.#secrets !== null) this.#planChanged(this.#secrets.token);
	}

	/** The account's id while unlocked: whose cache the inbox opens. Not a secret: the server names it in every sign-in. */
	get accountId(): string | null {
		return this.#secrets?.accountId ?? null;
	}

	/**
	 * The token, for the live connection, which carries it in its first frame (a browser can't set headers on a WebSocket); null when
	 * not unlocked. It stays in memory like the rest.
	 */
	get liveToken(): string | null {
		return this.#secrets?.token ?? null;
	}

	/**
	 * Registers this browser for web push to the account (docs/PROTOCOL.md §4, Devices), with its subscription, its [name] sealed with
	 * the vault key so the server never reads it, and the topics the vault mutes, which then get no push. Sent again on every unlock
	 * and vault change: the registration follows the newest session.
	 */
	async registerBrowser(deviceId: string, subscription: BrowserSubscription, name: string): Promise<void> {
		const secrets = this.#requireOpen();
		const muted = (this.vault?.topics ?? []).filter((t) => t.muted).map((t) => t.topic_id);
		const sealedName = await sealDeviceName(secrets.vaultDataKey, deviceId, name);
		try {
			await this.#api.registerDevice(secrets.token, deviceId, {
				platform: 'web',
				push_token: subscription.endpoint,
				sealed_name: sealedName,
				muted_topic_ids: muted,
				web_push_keys: { p256dh: subscription.p256dh, auth: subscription.auth }
			});
		} catch (error) {
			this.#refused(error);
			throw error;
		}
	}

	/** The account's devices and browsers getting notifications, each name opened here; the server never sees one. */
	async devices(): Promise<DeviceList> {
		const secrets = this.#requireOpen();
		const list = await this.#api.devices(secrets.token).catch((error: unknown) => {
			this.#refused(error);
			throw error;
		});
		const devices = await Promise.all(
			list.devices.map(async (d): Promise<DeviceEntry> => {
				const sealed = d.sealed_name;
				// A name that won't open (sealed for another device id, or by a client that got it wrong) shows as unnamed.
				const name =
					sealed === null ? null : await openDeviceName(secrets.vaultDataKey, d.id, sealed).catch(() => null);
				return {
					id: d.id,
					kind: d.platform === 'web' ? 'browser' : 'device',
					name,
					createdAtMs: d.created_at_ms,
					registeredAtMs: d.registered_at_ms,
					expiresAtMs: d.expires_at_ms
				};
			})
		);
		return { devices, max: list.max_device_count };
	}

	/**
	 * Removes a device of the account, if it still has it: this browser's own is only unregistered, another one is also signed out
	 * (docs/PROTOCOL.md §4, Devices).
	 */
	async removeDevice(deviceId: string): Promise<void> {
		const secrets = this.#requireOpen();
		try {
			await this.#api.removeDevice(secrets.token, deviceId);
		} catch (error) {
			this.#refused(error);
			throw error;
		}
	}

	/** The relay refused the token on the live connection: lock, as a refusal of a request does. */
	sessionEnded(): void {
		this.#refused(new ApiError(401, 'invalid_token', 'The relay refused the token'));
	}

	/**
	 * Seals [payload] here with the topic's publish key and sends only the ciphertext, which the relay keeps for [ttlSeconds]. The
	 * message comes back on the live connection like any other. A webhook topic's is posted to its URL instead, as any app would, and
	 * answered with only the stored message's id and when it runs out.
	 */
	async publish(
		topicId: string,
		payload: NotificationInput,
		ttlSeconds: number
	): Promise<RelayMessage | WebhookReceipt> {
		const topic = this.vault?.topics.find((t) => t.topic_id === topicId);
		if (topic === undefined) throw new ApiError(404, 'unknown_topic', 'No such topic in this vault');
		const priority = payload.priority ?? 3;
		if (topicKind(topic) === 'webhook') {
			// As any app would post it: the documented JSON, to the topic's URL, for the server to seal as it arrives.
			const hook = topic.webhook_token ?? null;
			if (hook === null) throw new WebhookUrlMissingError(topicId);
			const title = payload.title ?? null;
			try {
				return await this.#api.publishWebhook(hook, {
					...(title === null ? {} : { title }),
					body: payload.body,
					priority,
					ttl_seconds: ttlSeconds
				});
			} catch (error) {
				this.#planRefusal(error);
				if (!(error instanceof ApiError && error.code === 'unknown_topic')) throw error;
				await this.refreshVault();
				throw new WebhookUrlStoppedError(topicId);
			}
		}
		const ciphertext = await seal(topic.public_key, { ...payload, priority, sent_at_ms: this.#now() });
		try {
			return await this.#api.publish(topicId, {
				version: WhspProtocol.VERSION,
				ciphertext,
				ttl_seconds: ttlSeconds,
				priority
			});
		} catch (error) {
			this.#planRefusal(error);
			// The account no longer holds this sealed topic, or it was deleted elsewhere and this vault is behind.
			if (error instanceof ApiError && error.code === 'unknown_topic') this.topicsSuspected([topicId]);
			throw error;
		}
	}

	/** A send the plan refused: what the page shows of the plan is out of date (paused here, a cap lowered elsewhere). */
	#planRefusal(error: unknown): void {
		const secrets = this.#secrets;
		if (secrets === null || !(error instanceof ApiError)) return;
		if (error.code === 'topic_disabled' || error.code === 'topic_limit') this.#planChanged(secrets.token);
	}

	/** Deletes a message from the relay; it leaves every screen when the relay says it was removed. */
	async deleteMessage(topicId: string, messageId: string): Promise<void> {
		const secrets = this.#requireOpen();
		try {
			await this.#api.deleteMessage(secrets.token, topicId, messageId);
		} catch (error) {
			this.#refused(error);
			throw error;
		}
	}

	/** The server's copy of the CLI pairing [userCode] names: which device asks, with which key. */
	async lookupPairing(userCode: string): Promise<PairingLookup> {
		const secrets = this.#requireOpen();
		try {
			return await this.#api.lookupPairing(secrets.token, normalizeUserCode(userCode));
		} catch (error) {
			this.#refused(error);
			throw error;
		}
	}

	/**
	 * Signs the CLI behind [userCode] in to this account (docs/PROTOCOL.md §5): mints the CLI its own token, then seals
	 * `{ account_id, email, token, vault_data_key }` to [cliPublicKey], bound to the code, and sends only that. When the server's
	 * copy of the key isn't [cliPublicKey] nothing is sealed and the minted token dies with the pairing.
	 */
	async approvePairing(userCode: string, cliPublicKey: string): Promise<void> {
		const secrets = this.#requireOpen();
		const code = normalizeUserCode(userCode);
		// Read before the first await: a lock while the server answers overwrites the key bytes.
		const bundle = {
			account_id: secrets.accountId,
			email: secrets.email,
			vault_data_key: encodeKeyBase64Url(secrets.vaultDataKey)
		};
		try {
			const kept = this.#sealedPairing;
			let sealed = kept?.code === code && kept.cliPublicKey === cliPublicKey ? kept.sealed : null;
			if (sealed === null) {
				const minted = await this.#api.mintCliToken(secrets.token, code);
				if (minted.cli_public_key !== cliPublicKey) throw new PairingKeyMismatchError();
				sealed = await sealDeviceBundle(cliPublicKey, code, { ...bundle, token: minted.cli_session_token });
				this.#sealedPairing = { code, cliPublicKey, sealed };
			}
			await this.#api.approvePairing(secrets.token, code, sealed);
			this.#sealedPairing = null;
		} catch (error) {
			this.#refused(error);
			throw error;
		}
	}

	/** Saves edits one at a time, so two quick ones don't race each other to the same revision. */
	#edit(change: (vault: VaultJson) => VaultJson): Promise<void> {
		const save = this.#saves.then(() => this.#save(change));
		this.#saves = save.catch(() => undefined);
		return save;
	}

	/**
	 * Applies [change] to the vault's JSON and saves with `expected_revision`; on `409 vault_conflict`, re-reads the vault and applies
	 * it again to what was read, so the fields another device wrote meanwhile are kept too.
	 */
	async #save(change: (vault: VaultJson) => VaultJson): Promise<void> {
		for (let attempt = 1; ; attempt++) {
			const secrets = this.#requireOpen();
			const current = secrets.vault;
			const changed = change(current);
			if (changed === current) return;
			const next = { ...changed, updated_at_ms: this.#now() };
			const view = readVault(next);
			try {
				const encrypted = await encryptVaultJson(secrets.vaultDataKey, next);
				const record = await this.#api.putVault(secrets.token, secrets.revision, encrypted);
				if (this.#secrets !== secrets) return;
				secrets.revision = record.revision;
				secrets.vault = next;
				this.vault = view;
				return;
			} catch (error) {
				if (error instanceof ApiError && error.code === 'vault_conflict' && attempt < SAVE_ATTEMPTS) {
					await this.#reload(secrets);
					continue;
				}
				this.#refused(error);
				throw error;
			}
		}
	}

	/**
	 * Fetches the vault again for a topic made on another device, which the inbox heard from before this browser's copy of the vault
	 * named it (docs/PROTOCOL.md §3, Sync). It waits for any save under way, so an answer read before that save can't put the older
	 * vault back. Never throws: offline, or refused, the vault this device has stays (a refused token locks the app as ever).
	 */
	refreshVault(): Promise<void> {
		return this.#refreshQueued().then(() => undefined);
	}

	/** [refreshVault], saying whether the server answered: only then does the vault held say what the server's does. */
	#refreshQueued(): Promise<boolean> {
		const refresh = this.#saves.then(() => this.#reloadQuietly());
		this.#saves = refresh;
		return refresh;
	}

	/**
	 * Topics that may have left the account: one the check of the topics didn't find, a `topic_removed`, a page or a send answered
	 * `unknown_topic`. Most often the topic was deleted on another device, which takes it out of the vault before it unregisters it,
	 * so the vault is fetched again first: a sealed topic the fresh vault still holds is registered again ([registerAgain]), and a
	 * webhook topic's registration is sent again by the check of the topics. Only topics in the vault as they're named count, so
	 * this device's own deletions (out of the vault first) cost nothing; named while a fetch runs, they wait for the next one. A
	 * fetch that fails changes nothing: the next check of the topics tries again.
	 */
	topicsSuspected(topicIds: readonly string[]): void {
		const secrets = this.#secrets;
		if (secrets === null) return;
		const held = new Set(readVault(secrets.vault).topics.map((t) => t.topic_id));
		for (const id of topicIds) if (held.has(id)) this.#suspects.add(id);
		if (this.#suspects.size === 0 || this.#confirming) return;
		this.#confirming = true;
		this.suspectsChecked = this.#confirmSuspects(secrets).finally(() => {
			this.#confirming = false;
			// Named for another session (a lock and an unlock while this ran): theirs now.
			if (this.#suspects.size > 0) this.topicsSuspected([]);
		});
	}

	async #confirmSuspects(secrets: Secrets): Promise<void> {
		while (this.#suspects.size > 0) {
			const named = [...this.#suspects];
			this.#suspects.clear();
			const answered = await this.#refreshQueued();
			if (this.#secrets !== secrets) {
				this.#suspects.clear();
				return;
			}
			if (!answered) continue;
			const topics = readVault(secrets.vault).topics;
			let hooks = false;
			for (const id of named) {
				const topic = topics.find((t) => t.topic_id === id);
				if (topic === undefined) continue;
				if (topicKind(topic) === 'webhook') hooks = true;
				else await this.#registerAgain(secrets, id);
				if (this.#secrets !== secrets) return;
			}
			if (hooks) void this.checkTopics();
		}
	}

	/**
	 * Registers sealed topic [topicId] again, as its keys are in the vault but the server lost it (an old client, a registration
	 * lost): it takes messages again. One the server won't take back (the account's topic cap, an id another account holds) is
	 * named gone; without an answer nothing changes, and the next check of the topics tries again.
	 */
	async #registerAgain(secrets: Secrets, topicId: string): Promise<void> {
		try {
			await this.#api.registerTopic(secrets.token, topicId);
			if (this.#secrets !== secrets) return;
			this.#gone = new Set([...this.#gone].filter((id) => id !== topicId));
		} catch (error) {
			if (this.#secrets !== secrets) return;
			if (error instanceof ApiError && REGISTRATION_REFUSED.has(error.code))
				this.#gone = new Set([...this.#gone, topicId]);
			else this.#refused(error);
		}
	}

	/**
	 * Fetches the vault again for what another device changed (a webhook URL it replaced), when the answer at hand is something
	 * else: the caller reports its own error, so a failed fetch here only leaves the vault as it was. True when the server answered
	 * for this session: the vault held is then the server's, or newer.
	 */
	async #reloadQuietly(): Promise<boolean> {
		const secrets = this.#secrets;
		if (secrets === null) return false;
		try {
			await this.#reload(secrets);
			return this.#secrets === secrets;
		} catch {
			// #reload has already locked the app on a refused token; anything else keeps the vault this device has.
			return false;
		}
	}

	async #reload(secrets: Secrets): Promise<void> {
		try {
			const record = await this.#api.vault(secrets.token);
			// An answer from before a save that landed since (a read outside the queue, or one held up on its way) would put the older
			// vault back; one at the revision held changes nothing, and taking it again would wake everything that follows the vault.
			if (record.revision <= secrets.revision) return;
			const opened = await this.#openVault(secrets.vaultDataKey, record.encrypted_vault);
			if (this.#secrets !== secrets) return;
			secrets.revision = record.revision;
			secrets.vault = opened.json;
			this.vault = opened.view;
		} catch (error) {
			this.#refused(error);
			throw error;
		}
	}

	/**
	 * Gives the server the token the vault holds for webhook topic [topicId], with the vault's revision (docs/PROTOCOL.md §4):
	 * [how] `register` for a topic it may not hold yet, `set` for one it holds. Both are safe to repeat. On `409 vault_conflict`
	 * another device saved the vault meanwhile, so it's read again and its token sent instead: never one it replaced. A topic no
	 * longer in the vault, or without a token, has nothing to send.
	 */
	async #sendWebhookToken(topicId: string, how: 'register' | 'set'): Promise<void> {
		for (let attempt = 1; ; attempt++) {
			const secrets = this.#requireOpen();
			const topic = readVault(secrets.vault).topics.find((t) => t.topic_id === topicId);
			const token = topic === undefined || topicKind(topic) !== 'webhook' ? null : (topic.webhook_token ?? null);
			if (topic === undefined || token === null) return;
			try {
				if (how === 'register')
					await this.#api.registerWebhookTopic(secrets.token, topicId, topic.public_key, token, secrets.revision);
				else await this.#api.setWebhookToken(secrets.token, topicId, token, secrets.revision);
				return;
			} catch (error) {
				if (error instanceof ApiError && error.code === 'webhook_token_differs' && how === 'register') {
					how = 'set';
					continue;
				}
				if (error instanceof ApiError && error.code === 'vault_conflict' && attempt < SAVE_ATTEMPTS) {
					await this.#reload(secrets);
					continue;
				}
				this.#refused(error);
				throw error;
			}
		}
	}

	/**
	 * Checks the vault's topics against the account's, as an unlock does: each load of the topics calls it, and the inbox when it
	 * starts over, so a sealed topic the server lost is registered again, and a new URL or a topic whose call failed reaches the
	 * server without signing in again. One check at a time; it never rejects.
	 */
	checkTopics(): Promise<void> {
		const secrets = this.#secrets;
		if (secrets === null) return Promise.resolve();
		if (this.#topicCheck?.secrets !== secrets) {
			const check = { secrets, done: Promise.resolve() };
			check.done = this.#checkTopics(secrets).finally(() => {
				if (this.#topicCheck === check) this.#topicCheck = null;
			});
			this.#topicCheck = check;
		}
		this.topicsChecked = this.#topicCheck.done;
		return this.#topicCheck.done;
	}

	/**
	 * After an unlock, on a load of the topics, or when the inbox starts over: lists the account's topics. A sealed topic of the vault
	 * that isn't listed goes to [topicsSuspected], to be registered again (its ids are taken first: one added elsewhere meanwhile is
	 * registered before it's in a vault, so it can't be missed by a list read before). Then sends again each webhook token the vault holds that the server doesn't (a topic it
	 * doesn't list, or lists with another token's hash), as when a call failed after the vault was saved. Quietly: whatever fails is
	 * tried at the next check, and a list that fails changes nothing.
	 */
	async #checkTopics(secrets: Secrets): Promise<void> {
		const topics = readVault(secrets.vault).topics;
		const sealed = topics.filter((t) => topicKind(t) === 'sealed').map((t) => t.topic_id);
		const hooks = topics.filter((t) => topicKind(t) === 'webhook');
		try {
			const listed = await this.#api.topics(secrets.token);
			if (this.#secrets !== secrets) return;
			const held = new Set(listed.map((t) => t.topic_id));
			// A topic listed is carried again; one missing is registered again once a fresh vault says it's still held, as a deletion
			// on another device that this vault hasn't seen yet takes it out of the vault before off the account.
			this.#gone = new Set([...this.#gone].filter((id) => !held.has(id)));
			const missing = sealed.filter((id) => !held.has(id));
			if (missing.length > 0) this.topicsSuspected(missing);
			for (const topic of hooks) {
				const token = topic.webhook_token ?? null;
				if (token === null) continue;
				if (this.#secrets !== secrets) return;
				const held = listed.find((t) => t.topic_id === topic.topic_id);
				try {
					if (held === undefined) await this.#sendWebhookToken(topic.topic_id, 'register');
					else if (held.kind === 'webhook' && held.webhook_token_hash !== (await webhookTokenHash(token)))
						await this.#sendWebhookToken(topic.topic_id, 'set');
				} catch {
					// This topic waits for the next check; the others are still checked.
				}
			}
		} catch (error) {
			// A refused token has locked the app already; anything else waits for the next check.
			this.#refused(error);
		}
	}

	/**
	 * [openVault], reloading the page for a vault a newer whsp saved: the page then goes, so this waits for it, and nothing behind it
	 * goes on. Where it won't reload, the [NewerVaultError] is thrown to be shown.
	 */
	async #openVault(vaultDataKey: Bytes, encryptedVault: string): Promise<OpenedVault> {
		try {
			return await openVault(vaultDataKey, encryptedVault);
		} catch (error) {
			if (error instanceof NewerVaultError && this.#reloadForUpdate()) return new Promise<never>(() => undefined);
			throw error;
		}
	}

	/** A revoked or unknown token locks the app: the keys go, the email stays for the password prompt. */
	#refused(error: unknown): void {
		if (error instanceof ApiError && error.code === 'invalid_token') {
			this.#close('locked');
			this.expired = true;
		}
	}

	async #unlock(
		response: AuthSession,
		unwrap: () => Promise<Bytes>
	): Promise<{ vaultDataKey: Bytes; vault: OpenedVault }> {
		try {
			const vaultDataKey = await unwrap();
			return { vaultDataKey, vault: await this.#openVault(vaultDataKey, response.vault.encrypted_vault) };
		} catch (error) {
			// Signed in but the vault won't open (it was written wrong): don't leave a live token behind.
			await this.#api.logout(response.token).catch(() => undefined);
			throw error;
		}
	}

	#open(response: AuthSession, vaultDataKey: Bytes, vault: OpenedVault): void {
		this.#close('unlocked');
		this.#secrets = {
			accountId: response.account_id,
			email: response.email,
			token: response.token,
			vaultDataKey,
			revision: response.vault.revision,
			vault: vault.json
		};
		this.email = response.email;
		this.vault = vault.view;
		this.expired = false;
		this.deleted = false;
		this.#remembered.set(response.email);
		void this.checkTopics();
	}

	#close(status: SessionStatus): void {
		// Overwrite the key bytes this object holds; WebCrypto keeps its own copies only for the length of a call.
		this.#secrets?.vaultDataKey.fill(0);
		this.#secrets = null;
		this.#sealedPairing = null;
		this.#gone = new Set();
		this.#suspects.clear();
		this.vault = null;
		this.status = status;
	}

	#requireOpen(): Secrets {
		if (this.#secrets === null) throw new ApiError(401, 'invalid_token', 'Not signed in');
		return this.#secrets;
	}
}

/** The email in localStorage, or nowhere when storage is off (a private window may refuse it). */
export function localEmailMemory(key = 'whsp.email'): EmailMemory {
	const storage = (): Storage | null => {
		try {
			return typeof localStorage === 'undefined' ? null : localStorage;
		} catch {
			return null;
		}
	};
	return {
		get: () => {
			try {
				return storage()?.getItem(key) ?? null;
			} catch {
				return null;
			}
		},
		set: (email) => {
			try {
				storage()?.setItem(key, email);
			} catch {
				// Storage full or refused: the next load just asks for the email too.
			}
		},
		clear: () => {
			try {
				storage()?.removeItem(key);
			} catch {
				// As above.
			}
		}
	};
}

/** An [EmailMemory] in a variable, for tests. */
export function memoryEmailMemory(initial: string | null = null): EmailMemory {
	let email = initial;
	return {
		get: () => email,
		set: (value) => (email = value),
		clear: () => (email = null)
	};
}

/**
 * The refusal (`426`) of a client too old for the server: about this whsp, not about what it asked. Forced updates bring a shared
 * one to the API client; once they're merged, this uses that instead.
 */
const UPDATE_REQUIRED = 'update_required';

/** Whether [error] is the server refusing a new webhook topic itself: a `4xx` that isn't about the session, the vault or the client. */
function isTopicRefusal(error: unknown): boolean {
	return (
		error instanceof ApiError &&
		error.status >= 400 &&
		error.status < 500 &&
		error.code !== 'invalid_token' &&
		error.code !== 'vault_conflict' &&
		error.code !== UPDATE_REQUIRED
	);
}
