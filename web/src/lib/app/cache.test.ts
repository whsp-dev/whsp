import { describe } from 'vitest';
import { MemoryCache } from './cache';
import { cacheContract } from './cacheContract';

describe('memory cache', () => {
	cacheContract(() => Promise.resolve(new MemoryCache()));
});
