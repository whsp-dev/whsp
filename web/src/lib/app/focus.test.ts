import { expect, test } from 'vitest';
import { inPlaceOf } from './focus';

test('the next item takes the place of a deleted one', () => {
	expect(inPlaceOf(['a', 'c'], 1)).toBe('c');
	expect(inPlaceOf(['b', 'c'], 0)).toBe('b');
});

test('the last item deleted gives its place to the one before', () => {
	expect(inPlaceOf(['a', 'b'], 2)).toBe('b');
});

test('nothing takes the place of the only item', () => {
	expect(inPlaceOf<string>([], 0)).toBeUndefined();
});

test('an item that was not in the list gives no place', () => {
	expect(inPlaceOf(['a'], -1)).toBeUndefined();
});
