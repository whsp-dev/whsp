import type { ServerConfig } from '$lib/api/client';
import { WhspProtocol } from '$lib/crypto';

/**
 * The caps every account on this server has (`GET /v1/config`, docs/PROTOCOL.md §3): what the topics page counts against and the
 * send form offers lifetimes up to. The protocol's defaults until [load] has heard from the server; the server enforces its own
 * whatever this says.
 */
export class Limits {
	topics = $state<number>(WhspProtocol.MAX_TOPICS_PER_ACCOUNT);
	/** Only ever the server's: null until it says, and when it has no cap. */
	devices = $state<number | null>(null);
	messagesPerDay = $state<number | null>(null);
	maxTtlSeconds = $state<number>(WhspProtocol.MAX_TTL_SECONDS);
	/** Whether a new topic may receive messages by webhook: off until the server says it takes them, so only Sealed is offered. */
	webhooks = $state(false);

	#loaded: Promise<void> | null = null;

	constructor(private readonly config: () => Promise<ServerConfig>) {}

	/** Asks the server once; a failure (offline) is asked again next time. */
	load(): Promise<void> {
		this.#loaded ??= this.config().then(
			(config) => this.apply(config),
			() => {
				this.#loaded = null;
			}
		);
		return this.#loaded;
	}

	apply(config: ServerConfig): void {
		this.topics = config.max_topic_count;
		this.devices = config.max_device_count;
		this.messagesPerDay = config.max_daily_message_count;
		this.maxTtlSeconds = config.max_ttl_seconds;
		this.webhooks = config.allow_webhooks;
	}
}
