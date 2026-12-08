import { expect, test, type Locator, type Page } from '@playwright/test';

// The landing page: the hero's demo seals for real and the relay pane never shows the message, the Get started tabs open on the
// visitor's platform, and everything works from the keyboard and on a 375 px phone.

const LINUX = 'Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/140.0.0.0 Safari/537.36';
const WINDOWS =
	'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/140.0.0.0 Safari/537.36';
const ANDROID =
	'Mozilla/5.0 (Linux; Android 14; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/140.0.0.0 Mobile Safari/537.36';

/** Presses Tab until [target] has focus, failing after [limit] presses. */
async function tabTo(page: Page, target: Locator, limit = 40) {
	for (let i = 0; i < limit; i++) {
		if (await target.evaluate((element) => element === document.activeElement)) return;
		await page.keyboard.press('Tab');
	}
	await expect(target).toBeFocused();
}

/** The landing page with motion reduced, so each send seals, travels and opens at once. */
async function open(page: Page) {
	await page.emulateMedia({ reducedMotion: 'reduce' });
	await page.goto('/');
	await expect(page.getByTestId('device-notes').getByText('backup finished')).toBeVisible();
}

test.describe('the hero demo', () => {
	test('a message is sealed and opened and the relay sees only ciphertext', async ({ page }) => {
		await open(page);
		await page.getByLabel('Message to seal and send').fill('the cat is on the keyboard');
		await page.getByRole('button', { name: 'Send' }).click();

		const notes = page.getByTestId('device-notes');
		await expect(notes.getByRole('listitem').first()).toContainText('the cat is on the keyboard');
		const relay = page.getByTestId('relay');
		await expect(relay).not.toContainText('the cat is on the keyboard');
		await expect(relay).not.toContainText('backups');
		await expect(page.getByTestId('relay-topic')).toHaveText(/^[A-Za-z0-9_-]{22}$/);
		// Version 1 and a 65-byte one-time key, of which 10 bytes show; the nonce and 20 bytes of ciphertext; then the 16-byte tag.
		await expect(page.getByTestId('envelope-hex')).toHaveText(
			/^010041[0-9a-f]{20} ?\[\+55\sB\] ?[0-9a-f]{64} ?\[\+\d+\sB\] ?[0-9a-f]{32}$/
		);
		await expect(page.getByRole('status').filter({ hasText: 'your device opened' })).toContainText(
			'the cat is on the keyboard'
		);
	});

	test('an example message is sent to its own topic', async ({ page }) => {
		await open(page);
		const topicBefore = await page.getByTestId('relay-topic').innerText();
		await page.getByRole('group', { name: 'Example messages' }).getByRole('button', { name: 'CI deploy' }).click();
		const newest = page.getByTestId('device-notes').getByRole('listitem').first();
		await expect(newest).toContainText('v1.4.2 is live on production');
		await expect(newest).toContainText('deploys');
		await expect(page.getByTestId('relay-topic')).not.toHaveText(topicBefore);
		await expect(page.getByLabel('Message to seal and send')).toHaveValue('v1.4.2 is live on production');
	});

	test('the demo runs once by itself and types the command when motion is welcome', async ({ page }) => {
		await page.emulateMedia({ reducedMotion: 'no-preference' });
		await page.goto('/');
		await expect(page.getByTestId('terminal')).toContainText('$whsp pub "backup');
		await expect(page.getByTestId('device-notes').getByText('backup finished')).toBeVisible({ timeout: 15_000 });
		await expect(page.getByTestId('terminal')).toContainText('202 Accepted');
	});
});

test.describe('get started on linux', () => {
	test.use({ userAgent: LINUX });

	test('opens on the linux tab', async ({ page }) => {
		await page.goto('/');
		await expect(page.getByRole('tab', { name: 'Linux', exact: true })).toHaveAttribute('aria-selected', 'true');
		await expect(page.getByTestId('detected-platform')).toHaveText('Detected Linux. Not right? Pick another.');
		await expect(page.getByRole('tabpanel', { name: 'Linux', exact: true })).toContainText('sudo apt install whsp-cli');
		await expect(page.getByRole('link', { name: 'Install the CLI' })).toBeVisible();
	});
});

test.describe('get started on windows', () => {
	test.use({ userAgent: WINDOWS });

	test('opens on the windows tab and points to the web app or wsl', async ({ page }) => {
		await page.goto('/');
		await expect(page.getByRole('tab', { name: 'Windows' })).toHaveAttribute('aria-selected', 'true');
		await expect(page.getByRole('tabpanel', { name: 'Windows' })).toContainText('There’s no Windows CLI.');
		await expect(page.getByRole('tabpanel', { name: 'Windows' })).toContainText('wsl --install');
		await expect(page.getByRole('link', { name: 'How to start' })).toBeVisible();
	});
});

test.describe('get started on a phone', () => {
	test.use({ userAgent: ANDROID });

	test('opens on the phone tab and points to the apps', async ({ page }) => {
		await page.goto('/');
		await expect(page.getByRole('tab', { name: 'Mobile' })).toHaveAttribute('aria-selected', 'true');
		await expect(page.getByRole('tabpanel', { name: 'Mobile' })).toContainText('Install the app');
		await expect(page.getByRole('link', { name: 'How to start' })).toBeVisible();
	});
});

test('the demo says it shows a sealed topic and links to the webhook way', async ({ page }) => {
	await open(page);
	await page.getByRole('link', { name: 'webhook topic' }).click();
	await expect(page.getByRole('heading', { level: 2, name: 'Two ways in' })).toBeInViewport();
	await expect(page.locator('#ways')).toContainText('Home Assistant');
});

test.describe('on a 375 px phone', () => {
	test.use({ viewport: { width: 375, height: 812 } });

	test('nothing scrolls sideways on any tab', async ({ page }) => {
		await open(page);
		const overflow = () => page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth);
		expect(await overflow()).toBeLessThanOrEqual(0);
		for (const name of ['macOS', 'Linux', 'Windows', 'Mobile']) {
			await page.getByRole('tab', { name, exact: true }).click();
			expect(await overflow(), name).toBeLessThanOrEqual(0);
		}
	});
});

test.describe('from the keyboard', () => {
	test.skip(
		({ browserName }) => browserName === 'webkit',
		'Safari on a Mac does not Tab to buttons unless full keyboard access is on, so Tab can not be what reaches them there'
	);
	test.use({ userAgent: LINUX });

	test('the theme switch moves with the arrow keys', async ({ page }) => {
		await page.emulateMedia({ colorScheme: 'dark' });
		await page.goto('/');
		await tabTo(page, page.getByRole('radio', { name: 'System' }));
		await page.keyboard.press('ArrowRight');
		await expect(page.locator('html')).toHaveAttribute('data-theme', 'light');
		await expect(page.getByRole('radio', { name: 'Light' })).toBeFocused();
		await page.keyboard.press('ArrowRight');
		await expect(page.locator('html')).toHaveAttribute('data-theme', 'dark');
		await expect(page.getByRole('radio', { name: 'Dark' })).toBeChecked();
	});

	test('a message is typed and sent with enter', async ({ page }) => {
		await open(page);
		const field = page.getByLabel('Message to seal and send');
		await tabTo(page, field);
		await page.keyboard.press('ControlOrMeta+a');
		await page.keyboard.type('sent without a mouse');
		await page.keyboard.press('Enter');
		await expect(page.getByTestId('device-notes').getByRole('listitem').first()).toContainText('sent without a mouse');
		await expect(field).toBeFocused();

		await tabTo(page, page.getByRole('button', { name: 'NAS disk' }));
		await page.keyboard.press('Enter');
		await expect(page.getByTestId('device-notes').getByRole('listitem').first()).toContainText(
			'disk /volume1 is 91% full'
		);
	});

	test('the platform tabs move with the arrow keys home and end', async ({ page }) => {
		await page.goto('/');
		const linux = page.getByRole('tab', { name: 'Linux', exact: true });
		await expect(linux).toHaveAttribute('aria-selected', 'true');
		await tabTo(page, linux);

		await page.keyboard.press('ArrowRight');
		await expect(page.getByRole('tab', { name: 'Windows' })).toBeFocused();
		await expect(page.getByRole('tabpanel', { name: 'Windows' })).toBeVisible();
		await expect(page.getByTestId('detected-platform')).toHaveText('Showing instructions for Windows.');

		await page.keyboard.press('End');
		await expect(page.getByRole('tab', { name: 'Mobile' })).toHaveAttribute('aria-selected', 'true');
		await page.keyboard.press('ArrowRight');
		await expect(page.getByRole('tab', { name: 'macOS' })).toHaveAttribute('aria-selected', 'true');
		await page.keyboard.press('ArrowLeft');
		await expect(page.getByRole('tab', { name: 'Mobile' })).toHaveAttribute('aria-selected', 'true');
		await page.keyboard.press('Home');
		const mac = page.getByRole('tab', { name: 'macOS' });
		await expect(mac).toBeFocused();
		await expect(page.getByRole('tabpanel', { name: 'macOS' })).toBeVisible();
		await expect(page.getByRole('tabpanel', { name: 'Linux', exact: true })).toBeHidden();

		// One Tab stop for the whole list: the next Tab leaves it for the panel.
		await page.keyboard.press('Tab');
		await expect(page.getByRole('tabpanel', { name: 'macOS' })).toBeFocused();
	});
});
