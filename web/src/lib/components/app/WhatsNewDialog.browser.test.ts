import { afterEach, beforeEach, describe, expect, test } from 'vitest';
import { flushSync, mount, tick, unmount } from 'svelte';
import { newestRelease, SEEN_KEY } from '$lib/changelog/changelog';
import WhatsNewDialog from './WhatsNewDialog.svelte';

// The pop-up in a real browser, as a tap closes it on a phone: no Escape key to fall back on.

describe("what's new pop-up", () => {
	let dialog: ReturnType<typeof mount> | null = null;

	beforeEach(() => {
		// Seen before every release, so the newest's notable changes pop up.
		localStorage.setItem(SEEN_KEY, '');
		dialog = mount(WhatsNewDialog, { target: document.body });
		flushSync();
	});

	afterEach(async () => {
		if (dialog !== null) await unmount(dialog);
		dialog = null;
		localStorage.removeItem(SEEN_KEY);
		document.body.replaceChildren();
	});

	test('got it closes the pop-up and keeps the newest release as seen', async () => {
		const got = [...document.querySelectorAll('button')].find((button) => button.textContent.trim() === 'Got it');
		expect(document.querySelector('[role="alertdialog"]')).not.toBeNull();
		if (got === undefined) throw new Error('no Got it button');

		got.click();
		await tick();
		await expect.poll(() => document.querySelector('[role="alertdialog"]')).toBeNull();
		expect(localStorage.getItem(SEEN_KEY)).toBe(newestRelease()?.id);
	});
});
