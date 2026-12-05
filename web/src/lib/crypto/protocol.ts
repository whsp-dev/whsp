/** Wire constants shared with Kotlin's `WhspProtocol` (core/.../WhspModels.kt). */
export const WhspProtocol = {
	VERSION: 1,
	/** The Topic Vault format this client reads and writes; a vault with a higher `version` it only reads (§4). */
	VAULT_VERSION: 1,
	/** How many topics the server registers to one account (`403 topic_limit` past it). */
	MAX_TOPICS_PER_ACCOUNT: 100,
	PUB_PREFIX: 'whsp_pub_',
	SEC_PREFIX: 'whsp_sec_',
	REC_PREFIX: 'whsp_rec_',
	PAIR_PUB_PREFIX: 'whsp_pair_pub_',
	PAIR_SEC_PREFIX: 'whsp_pair_sec_',
	TOKEN_PREFIX: 'whsp_tok_',
	PBKDF2_ITERATIONS: 600_000
} as const;
