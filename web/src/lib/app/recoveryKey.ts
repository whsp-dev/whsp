// The one-time recovery key, as the person keeps it: shown once, copied or downloaded, and proved saved by typing its end back.

/** How many characters from the end of the key the person types back. */
export const CONFIRM_CHARS = 6;

/** Whether [typed] is the last [CONFIRM_CHARS] characters of [recoveryKey] (spaces around it ignored). */
export function confirmsRecoveryKey(recoveryKey: string, typed: string): boolean {
	return typed.trim() === recoveryKey.slice(-CONFIRM_CHARS);
}

/** The text file the key downloads as. */
export function recoveryKeyFile(email: string, recoveryKey: string, origin: string, nowMs: number): string {
	return [
		'whsp recovery key',
		'',
		`Account: ${email}`,
		`Server:  ${origin}`,
		`Made:    ${new Date(nowMs).toISOString()}`,
		'',
		recoveryKey,
		'',
		'This key opens your topics if you forget your password: with it, you set a new one at',
		`${origin}/app/recover. Nobody else can reset your password, whsp included.`,
		'Keep it somewhere safe and offline, like a password manager or on paper. Anyone with',
		'this key and your email can take over the account.',
		''
	].join('\n');
}

export function recoveryKeyFileName(email: string): string {
	const who = email.replace(/[^A-Za-z0-9._-]+/g, '_');
	return `whsp-recovery-key-${who}.txt`;
}
