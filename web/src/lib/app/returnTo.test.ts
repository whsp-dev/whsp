import { expect, test } from 'vitest';
import { appPathOf, returnTo, signInHref } from './returnTo';

const at = (path: string) => new URL(path, 'https://whsp.example.com');

test('a path of the app with its query and fragment is kept', () => {
	expect(appPathOf('/app')).toBe('/app');
	expect(appPathOf('/app/topics')).toBe('/app/topics');
	expect(appPathOf('/app/topics#new-topic')).toBe('/app/topics#new-topic');
	expect(appPathOf('/app/account?tab=x')).toBe('/app/account?tab=x');
	expect(appPathOf('/app/pair?code=ABCD-EFGH#pub=key')).toBe('/app/pair?code=ABCD-EFGH#pub=key');
});

test('anything that would leave the app is refused', () => {
	for (const raw of [
		'https://evil.example.com/app',
		'http://whsp.example.com/app/topics',
		'//evil.example.com/app',
		'///evil.example.com/app',
		'/\\evil.example.com/app',
		'\\\\evil.example.com/app',
		'/app\\..\\..\\evil',
		'javascript:alert(1)',
		'app/topics',
		'/',
		'/privacy',
		'/application',
		'/apps/topics',
		'/app/../privacy',
		'/app/%2e%2e/privacy',
		'/app/ topics',
		'/app/\ttopics',
		'/app/\ntopics',
		'',
		null
	]) {
		expect(appPathOf(raw), String(raw)).toBeNull();
	}
});

test('the sign-in pages are never where signing in leads', () => {
	expect(appPathOf('/app/sign-in')).toBeNull();
	expect(appPathOf('/app/sign-in?next=%2Fapp%2Ftopics')).toBeNull();
	expect(appPathOf('/app/sign-up')).toBeNull();
	expect(appPathOf('/app/recover')).toBeNull();
});

test('a page that needs an open vault sends sign-in back to it', () => {
	const href = signInHref(at('/app/topics#new-topic'));
	expect(href).toBe('/app/sign-in?next=%2Fapp%2Ftopics%23new-topic');
	const back = returnTo(at(href));
	expect(back.next).toBe('/app/topics#new-topic');
	expect(back.carry).toBe('?next=%2Fapp%2Ftopics%23new-topic');
	expect(back.pairing).toBeNull();
});

test('the inbox sends sign-in nowhere in particular', () => {
	expect(signInHref(at('/app'))).toBe('/app/sign-in');
	expect(returnTo(at('/app/sign-in'))).toEqual({ pairing: null, carry: '', next: '/app' });
	expect(returnTo(at('/app/sign-in?next=%2Fapp'))).toEqual({ pairing: null, carry: '', next: '/app' });
});

test('a return path that leaves the app falls back to the inbox', () => {
	for (const next of ['https://evil.example.com/', '//evil.example.com', '/\\evil.example.com', '/privacy']) {
		const url = at(`/app/sign-in?${new URLSearchParams({ next }).toString()}`);
		expect(returnTo(url)).toEqual({ pairing: null, carry: '', next: '/app' });
	}
});

test('a pairing is carried and leads back to the pairing page', () => {
	const back = returnTo(at('/app/sign-in?pair=abcd-efgh#pub=key&name=build%20box'));
	expect(back.pairing).toEqual({ code: 'ABCD-EFGH', cliPublicKey: 'key', deviceName: 'build box' });
	expect(back.carry).toBe('?pair=ABCD-EFGH#pub=key&name=build+box');
	expect(back.next).toBe('/app/pair?code=ABCD-EFGH#pub=key&name=build+box');
});

test('a pairing wins over a return path', () => {
	const back = returnTo(at('/app/sign-in?pair=ABCD-EFGH&next=%2Fapp%2Ftopics#pub=key'));
	expect(back.next).toBe('/app/pair?code=ABCD-EFGH#pub=key');
});
