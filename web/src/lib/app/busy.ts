/**
 * How long a busy state ("Saving…", a spinner in a button) shows at least, once shown. Most answers take a few milliseconds, so
 * without it the state flashes past too fast to read and looks like a glitch rather than a step. One value for the whole app.
 */
export const MIN_BUSY_MS = 700;

/**
 * Runs [work] and settles as it does (its value, or its error), but never sooner than [minMs] after it started: hold the busy
 * state around this, and it shows for at least that long.
 */
export async function atLeast<T>(work: Promise<T>, minMs: number = MIN_BUSY_MS): Promise<T> {
	const started = performance.now();
	try {
		return await work;
	} finally {
		const left = minMs - (performance.now() - started);
		if (left > 0) await new Promise((done) => setTimeout(done, left));
	}
}
