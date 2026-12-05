import { WhspProtocol } from '$lib/crypto';

// The choices the send form offers, the same as `whsp pub` takes: how long the relay keeps a message, and its priority.

export interface Lifetime {
	label: string;
	seconds: number;
}

/** From an hour to the week whsp.dev keeps at most; three days unless chosen. `whsp pub --ttl` takes the same (1h, 12h, 1d, 3d, 7d). */
export const LIFETIMES: readonly Lifetime[] = [
	{ label: '1 hour', seconds: 3_600 },
	{ label: '12 hours', seconds: 43_200 },
	{ label: '1 day', seconds: 86_400 },
	{ label: '3 days', seconds: WhspProtocol.DEFAULT_TTL_SECONDS },
	{ label: '7 days', seconds: WhspProtocol.MAX_TTL_SECONDS }
];

export interface Priority {
	value: number;
	label: string;
}

/** ntfy's five levels, as `whsp pub --priority` names them. The relay sees the number: phone push urgency will need it. */
export const PRIORITIES: readonly Priority[] = [
	{ value: 1, label: 'min' },
	{ value: 2, label: 'low' },
	{ value: 3, label: 'default' },
	{ value: 4, label: 'high' },
	{ value: 5, label: 'max' }
];

/** A priority's name; a number outside 1 to 5 (a newer sender's) is shown as the nearest. */
export function priorityLabel(value: number): string {
	const clamped = Math.min(5, Math.max(1, Math.round(value)));
	return PRIORITIES[clamped - 1]?.label ?? 'default';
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
	return count === 0 ? 'none yet' : count === 1 ? '1 message' : `${count} messages`;
}

/** How many of a topic's messages are loaded, when older ones may be left on the server. */
export function loadedCount(count: number, partial: boolean): string {
	if (!partial) return messageCount(count);
	return count === 0 ? 'none loaded' : `${String(count)} loaded`;
}
