import type { AccountStatus, AccountTopic, ServerConfig } from '$lib/api/client';
import { WhspProtocol } from '$lib/crypto';

/** What [Limits] asks the server: its caps for everyone, and, signed in, the account's own plan and which topics are paused. */
export interface LimitsSource {
	config: () => Promise<ServerConfig>;
	account: (token: string) => Promise<AccountStatus>;
	topics: (token: string) => Promise<AccountTopic[]>;
}

/**
 * The caps the account has: the server's free plan's (`GET /v1/config`) until [refresh] has heard the account's own (`GET /v1/account`,
 * docs/PROTOCOL.md §6, Plans), which the topics page counts against and the send form offers lifetimes up to. The protocol's defaults
 * until [load] has heard from the server; the server enforces its own whatever this says. Also the account's plan, the links to buy
 * Pro, and the topics paused past the plan's topic cap.
 */
export class Limits {
	topics = $state<number>(WhspProtocol.MAX_TOPICS_PER_ACCOUNT);
	/** Only ever the server's: null until it says, and when it has no cap. */
	devices = $state<number | null>(null);
	messagesPerDay = $state<number | null>(null);
	maxTtlSeconds = $state<number>(WhspProtocol.MAX_TTL_SECONDS);

	/** The account's plan, null until [refresh] hears it (or on a server from before plans). */
	plan = $state<AccountStatus | null>(null);
	/** Where to buy Pro; null on a server that sells nothing. */
	upgradeMonthlyUrl = $state<string | null>(null);
	upgradeYearlyUrl = $state<string | null>(null);
	/** The ids of the account's paused topics. */
	paused = $state<readonly string[]>([]);
	/** Whether the latest [refresh] failed (offline, the server down): the account page offers to ask again. */
	failed = $state(false);

	#loaded: Promise<void> | null = null;
	/** Bumped by each [refresh] and by [forget]: only the newest question's answer counts, never a slower earlier one. */
	#generation = 0;

	constructor(private readonly source: LimitsSource) {}

	/** Asks the server once; a failure (offline) is asked again next time. */
	load(): Promise<void> {
		this.#loaded ??= this.source.config().then(
			(config) => this.apply(config),
			() => {
				this.#loaded = null;
			}
		);
		return this.#loaded;
	}

	apply(config: ServerConfig): void {
		this.upgradeMonthlyUrl = config.upgrade_monthly_url;
		this.upgradeYearlyUrl = config.upgrade_yearly_url;
		if (this.plan !== null) return;
		this.topics = config.max_topic_count;
		this.devices = config.max_device_count;
		this.messagesPerDay = config.max_daily_message_count;
		this.maxTtlSeconds = config.max_ttl_seconds;
	}

	/**
	 * Asks for the account's plan and which of its topics are paused: on unlock, after a topic is added or deleted, when a send is
	 * refused for the plan, and after paying. A failure (offline, the server down) keeps what was known and sets [failed]. An answer
	 * that a later [refresh] or [forget] overtook is dropped: null, as is a failure.
	 */
	async refresh(token: string): Promise<AccountStatus | null> {
		const generation = ++this.#generation;
		this.failed = false;
		try {
			const [status, topics] = await Promise.all([this.source.account(token), this.source.topics(token)]);
			if (generation !== this.#generation) return null;
			this.applyAccount(status, topics);
			return status;
		} catch {
			if (generation === this.#generation) this.failed = true;
			return null;
		}
	}

	applyAccount(status: AccountStatus, topics: AccountTopic[]): void {
		this.plan = status;
		this.topics = status.max_topic_count;
		this.devices = status.max_device_count;
		this.messagesPerDay = status.max_daily_message_count;
		this.maxTtlSeconds = status.max_ttl_seconds;
		this.paused = topics.filter((t) => t.disabled).map((t) => t.topic_id);
	}

	/** Signed out or locked: the next account starts from the server's caps. */
	forget(): void {
		this.#generation++;
		this.failed = false;
		this.plan = null;
		this.paused = [];
		this.#loaded = null;
	}
}
