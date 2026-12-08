/** Wire constants shared with Kotlin's `WhspProtocol` (core/.../WhspModels.kt). */
export const WhspProtocol = {
	VERSION: 1,
	/**
	 * The Topic Vault format this client reads and writes. A vault with a higher `version` reloads the page for the current web (§4);
	 * raising this waits until `/v1/config`'s Android, iOS and CLI minimums all read the new format (design/force-update.md).
	 */
	VAULT_VERSION: 1,
	/**
	 * The most topics a server registers to one account (`403 topic_limit` past it), unless its operator lowers it: `GET /v1/config`
	 * says what it allows. The devices' cap has no default here: only the server says it (`max_device_count`, null for none).
	 */
	MAX_TOPICS_PER_ACCOUNT: 100,
	/** A device not registered again for this many days is deleted by the server's sweep (docs/PROTOCOL.md §4, Devices). */
	DEVICE_INACTIVE_DAYS: 60,
	/** The longest device name a client seals (`sealDeviceName`), in UTF-16 code units. */
	MAX_DEVICE_NAME_LENGTH: 100,
	PUB_PREFIX: 'whsp_pub_',
	SEC_PREFIX: 'whsp_sec_',
	REC_PREFIX: 'whsp_rec_',
	PAIR_PUB_PREFIX: 'whsp_pair_pub_',
	PAIR_SEC_PREFIX: 'whsp_pair_sec_',
	TOKEN_PREFIX: 'whsp_tok_',
	/** A webhook token's start (§1): the client makes the rest, Base64URL of [WEBHOOK_TOKEN_BYTES] random bytes. */
	HOOK_PREFIX: 'whsp_hook_',
	WEBHOOK_TOKEN_BYTES: 32,
	PBKDF2_ITERATIONS: 600_000,
	/**
	 * How long the relay keeps a message: an hour at least, three days unless the sender says, seven at most unless its operator
	 * changes it (`max_ttl_seconds` in `GET /v1/config`); a longer one is shortened.
	 */
	MIN_TTL_SECONDS: 3_600,
	DEFAULT_TTL_SECONDS: 259_200,
	MAX_TTL_SECONDS: 604_800
} as const;
