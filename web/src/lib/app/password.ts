import { graphemes } from './text';

// A hint about how guessable a new password is. The only rule is a minimum length (NIST SP 800-63B's eight characters): no
// required symbols or digits, since length does more than either. The estimate is rough on purpose: it counts the characters'
// variety, then takes off for repeats, runs, keyboard rows, the most common passwords and the person's own email.

export const PASSWORD_MIN = 8;

export type StrengthLevel = 'too-short' | 'weak' | 'fair' | 'good' | 'strong';

export interface Strength {
	level: StrengthLevel;
	/** 0 to 4, for the meter. */
	score: number;
	/** One sentence on what would help, or why it's fine. */
	hint: string;
}

const COMMON = [
	'password',
	'passw0rd',
	'letmein',
	'qwerty',
	'azerty',
	'abc123',
	'iloveyou',
	'admin',
	'welcome',
	'monkey',
	'dragon',
	'football',
	'baseball',
	'sunshine',
	'princess',
	'trustno1',
	'whsp'
];
const RUNS = ['abcdefghijklmnopqrstuvwxyz', '01234567890', 'qwertyuiop', 'asdfghjkl', 'zxcvbnm', 'azertyuiop'];

export function passwordStrength(password: string, email = ''): Strength {
	const chars = graphemes(password);
	if (chars.length < PASSWORD_MIN) {
		return { level: 'too-short', score: 0, hint: `Use at least ${PASSWORD_MIN} characters.` };
	}
	const lower = password.toLowerCase();
	const local = email.trim().toLowerCase().split('@')[0] ?? '';
	if (local.length >= 3 && lower.includes(local)) {
		return { level: 'weak', score: 1, hint: 'Leave your email out of it.' };
	}
	const common = COMMON.find((word) => lower.includes(word));
	if (common !== undefined && chars.length - common.length < 6) {
		return { level: 'weak', score: 1, hint: 'This is close to one of the most common passwords.' };
	}

	const bits = effectiveLength(chars) * Math.log2(alphabet(chars));
	if (bits < 40) return { level: 'weak', score: 1, hint: 'Make it longer: a few unrelated words work well.' };
	if (bits < 60) return { level: 'fair', score: 2, hint: 'Longer is better: add another word or two.' };
	if (bits < 80) return { level: 'good', score: 3, hint: 'Good. A little longer would make it strong.' };
	return { level: 'strong', score: 4, hint: 'Strong.' };
}

/** The size of the alphabet [chars] seem drawn from. */
function alphabet(chars: string[]): number {
	let size = 0;
	if (chars.some((c) => c >= 'a' && c <= 'z')) size += 26;
	if (chars.some((c) => c >= 'A' && c <= 'Z')) size += 26;
	if (chars.some((c) => c >= '0' && c <= '9')) size += 10;
	if (chars.some((c) => /^[\x20-\x7e]$/.test(c) && !/^[A-Za-z0-9]$/.test(c))) size += 33;
	if (chars.some((c) => c > '\x7e')) size += 100;
	return Math.max(size, 2);
}

/** The length, less a repeated character (`aaaa`) or a run along the alphabet or a keyboard row (`abcd`, `4321`, `qwer`). */
function effectiveLength(chars: string[]): number {
	let length = chars.length > 0 ? 1 : 0;
	for (let i = 1; i < chars.length; i++) {
		const a = (chars[i - 1] ?? '').toLowerCase();
		const b = (chars[i] ?? '').toLowerCase();
		const run = RUNS.some((row) => row.includes(a + b) || row.includes(b + a));
		length += a === b || run ? 0.25 : 1;
	}
	return length;
}
