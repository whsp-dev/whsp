import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { atLeast, MIN_BUSY_MS } from './busy';

describe('atLeast', () => {
	beforeEach(() => vi.useFakeTimers());
	afterEach(() => vi.useRealTimers());

	it('holds a quick answer until the minimum has passed', async () => {
		let settled = false;
		const result = atLeast(Promise.resolve('done')).then((value) => {
			settled = true;
			return value;
		});
		await vi.advanceTimersByTimeAsync(MIN_BUSY_MS - 1);
		expect(settled).toBe(false);
		await vi.advanceTimersByTimeAsync(1);
		await expect(result).resolves.toBe('done');
	});

	it('adds nothing to an answer slower than the minimum', async () => {
		let settled = false;
		const slow = new Promise<string>((done) => setTimeout(() => done('slow'), MIN_BUSY_MS + 300));
		const result = atLeast(slow).then((value) => {
			settled = true;
			return value;
		});
		await vi.advanceTimersByTimeAsync(MIN_BUSY_MS + 300);
		await Promise.resolve();
		expect(settled).toBe(true);
		await expect(result).resolves.toBe('slow');
	});

	it('holds a refusal too, then passes it on', async () => {
		const result = atLeast(Promise.reject(new Error('refused')));
		const caught = result.catch((error: unknown) => (error as Error).message);
		await vi.advanceTimersByTimeAsync(MIN_BUSY_MS);
		await expect(caught).resolves.toBe('refused');
	});
});
