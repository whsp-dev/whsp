/**
 * What takes the place of the item that was at [index] once it has left a list, [after] being the list without it: the next item,
 * else the one before, else nothing (the list's heading gets focus then). A delete moves focus here, never back to its gone button.
 */
export function inPlaceOf<T>(after: readonly T[], index: number): T | undefined {
	if (index < 0 || after.length === 0) return undefined;
	return after[Math.min(index, after.length - 1)];
}
