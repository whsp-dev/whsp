import { m } from '$lib/paraglide/messages';

// The one-time recovery key, as the person keeps it: shown once, copied or downloaded, and proved saved by typing its end back.

/** How many characters from the end of the key the person types back. */
export const CONFIRM_CHARS = 6;

/** Whether [typed] is the last [CONFIRM_CHARS] characters of [recoveryKey] (spaces around it ignored). */
export function confirmsRecoveryKey(recoveryKey: string, typed: string): boolean {
	return typed.trim() === recoveryKey.slice(-CONFIRM_CHARS);
}

/** The text file the key downloads as. Its words follow the page's language; the date stays ISO, for any reader. */
export function recoveryKeyFile(email: string, recoveryKey: string, origin: string, nowMs: number): string {
	return [
		m.app_recovery_file_title(),
		'',
		m.app_recovery_file_account({ email }),
		m.app_recovery_file_server({ origin }),
		m.app_recovery_file_made({ date: new Date(nowMs).toISOString() }),
		'',
		recoveryKey,
		'',
		m.app_recovery_file_use({ url: `${origin}/app/recover` }),
		m.app_recovery_file_keep(),
		''
	].join('\n');
}

export function recoveryKeyFileName(email: string): string {
	const who = email.replace(/[^A-Za-z0-9._-]+/g, '_');
	return `whsp-recovery-key-${who}.txt`;
}
