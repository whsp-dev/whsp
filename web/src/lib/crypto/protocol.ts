/** Wire constants shared with Kotlin's `WhspProtocol` (core/.../WhspModels.kt). */
export const WhspProtocol = {
	VERSION: 1,
	PUB_PREFIX: 'whsp_pub_',
	SEC_PREFIX: 'whsp_sec_',
	REC_PREFIX: 'whsp_rec_',
	PAIR_PUB_PREFIX: 'whsp_pair_pub_',
	PAIR_SEC_PREFIX: 'whsp_pair_sec_',
	TOKEN_PREFIX: 'whsp_tok_',
	PBKDF2_ITERATIONS: 600_000
} as const;
