import { WhspProtocol } from '$lib/crypto';
import { m } from '$lib/paraglide/messages';

// The choices the send form offers, the same as `whsp pub` takes: how long the relay keeps a message, and its priority.

export interface Lifetime {
	/** In the page's language, read when shown. */
	readonly label: string;
	seconds: number;
}

/** From an hour to a week; `whsp pub --ttl` takes the same (1h, 12h, 1d, 3d, 7d). [lifetimesUpTo] picks those a server keeps. */
export const LIFETIMES: readonly Lifetime[] = [
	lifetime(3_600, () => m.send_lifetime_hours({ count: 1 })),
	lifetime(43_200, () => m.send_lifetime_hours({ count: 12 })),
	lifetime(86_400, () => m.send_lifetime_days({ count: 1 })),
	lifetime(WhspProtocol.DEFAULT_TTL_SECONDS, () => m.send_lifetime_days({ count: 3 })),
	lifetime(WhspProtocol.MAX_TTL_SECONDS, () => m.send_lifetime_days({ count: 7 }))
];

/**
 * The lifetimes a server that keeps a message [maxSeconds] at most takes: those of [LIFETIMES] up to it, and its longest itself
 * when that isn't one of them (14 days).
 */
export function lifetimesUpTo(maxSeconds: number): readonly Lifetime[] {
	const within = LIFETIMES.filter((option) => option.seconds <= maxSeconds);
	if (within.some((option) => option.seconds === maxSeconds)) return within;
	const longest =
		maxSeconds % 86_400 === 0
			? lifetime(maxSeconds, () => m.send_lifetime_days({ count: maxSeconds / 86_400 }))
			: lifetime(maxSeconds, () => m.send_lifetime_hours({ count: Math.floor(maxSeconds / 3_600) }));
	return [...within, longest];
}

/** What the send form picks first: three days, or the server's longest when it keeps less (a day on whsp.dev). */
export function defaultLifetime(maxSeconds: number): number {
	return Math.min(WhspProtocol.DEFAULT_TTL_SECONDS, maxSeconds);
}

function lifetime(seconds: number, label: () => string): Lifetime {
	return {
		seconds,
		get label() {
			return label();
		}
	};
}

export interface Priority {
	value: number;
	/** In the page's language, read when shown. */
	readonly label: string;
}

/** ntfy's five levels, named as `whsp pub --priority` names them in English. The relay sees the number: phone push urgency will need it. */
export const PRIORITIES: readonly Priority[] = [
	m.message_priority_min,
	m.message_priority_low,
	m.message_priority_default,
	m.message_priority_high,
	m.message_priority_max
].map((name, i) => ({
	value: i + 1,
	get label() {
		return name();
	}
}));

/** A priority as one of the five levels: a number outside 1 to 5 (a newer sender's) is taken as the nearest. */
export function priorityLevel(value: number): number {
	return Math.min(5, Math.max(1, Math.round(value)));
}

/** A priority's name, for the nearest of the five levels. */
export function priorityLabel(value: number): string {
	return PRIORITIES[priorityLevel(value) - 1]?.label ?? m.message_priority_default();
}

/** Tags as typed: separated by commas, trimmed, empty ones dropped, as `whsp pub --tag` takes them. */
export function parseTags(text: string): string[] {
	return text
		.split(',')
		.map((tag) => tag.trim())
		.filter((tag) => tag !== '');
}

/** A topic name as a shell word for a `whsp` command shown on the page: as it is when the shell leaves it alone, else quoted. */
export function shellWord(name: string): string {
	return /^[\w.@%+=:,/-]+$/.test(name) ? name : `'${name.replaceAll("'", `'\\''`)}'`;
}

/** The CLI's server when none is given (`whsp login` with no `--server`). */
export const DEFAULT_SERVER = 'https://whsp.dev';

/** `whsp login` for the server at [origin]: bare on the CLI's default, with `--server` anywhere else. */
export function loginCommand(origin: string): string {
	return origin === DEFAULT_SERVER ? 'whsp login' : `whsp login --server ${shellWord(origin)}`;
}

/** How many messages a topic holds now, as a short phrase. */
export function messageCount(count: number): string {
	return m.cli_topic_count({ count });
}

/** How many of a topic's messages are loaded, when older ones may be left on the server. */
export function loadedCount(count: number, partial: boolean): string {
	return partial ? m.cli_topic_loaded({ count }) : messageCount(count);
}
