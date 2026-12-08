// whsp's crypto on WebCrypto alone, byte for byte with Kotlin's `core` (protocol/test-vectors.json is the contract).

export { NewerVaultError, WhspCryptoError } from './errors';
export { WhspProtocol } from './protocol';
export type { Bytes } from './bytes';
export type {
	DeviceBundlePayload,
	NotificationAction,
	NotificationInput,
	NotificationPayload,
	TopicKind,
	TopicVault,
	TopicVaultInput,
	VaultJson,
	VaultTopic,
	VaultTopicInput
} from './models';
export { isVaultEditable, readVault, topicKind, vaultVersion } from './models';
export {
	decodeKeyBase64Url,
	deriveTopicIdFromPublic,
	deriveTopicIdFromSecret,
	derivePublicKeyFromSecret,
	encodeKeyBase64Url,
	generateTopicKeyPair,
	isValidTopicId,
	type TopicKeyPair
} from './keys';
export { isValidWebhookToken, newWebhookToken, webhookTokenHash } from './webhookToken';
export { open, openText, openWithStoredKey, seal, sealText, storedTopicKey, type StoredTopicKey } from './sealedBox';
export {
	decryptVault,
	decryptVaultJson,
	decryptVaultText,
	deriveMasterKeys,
	deriveRecoveryKeys,
	encryptVault,
	encryptVaultJson,
	generateRecoveryKey,
	generateVaultDataKey,
	normalizeEmail,
	openDeviceName,
	sealDeviceName,
	unwrapVaultDataKey,
	wrapVaultDataKey,
	type DerivedMasterKeys,
	type DerivedRecoveryKeys,
	type WrapPurpose
} from './account';
export {
	generatePairingKeyPair,
	normalizeUserCode,
	openDeviceBundle,
	openDeviceBundleText,
	sealDeviceBundle,
	type PairingKeyPair
} from './pairing';
