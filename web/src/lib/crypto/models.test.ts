import { describe, expect, test } from 'vitest';
import {
	decodeDeviceBundle,
	decodePayload,
	decodeVault,
	encodePayload,
	encodeVault,
	isVaultEditable,
	topicKind,
	vaultVersion
} from './models';

describe('payload json', () => {
	test('a payload with only a body writes every default as kotlin does', () => {
		expect(encodePayload({ body: 'hi' })).toBe(
			'{"title":null,"body":"hi","priority":3,"tags":[],"click_url":null,"actions":[],"sent_at_ms":null}'
		);
	});

	test('missing fields read as their defaults and unknown fields are ignored', () => {
		expect(decodePayload('{"body":"hi","extra":1}')).toEqual({
			title: null,
			body: 'hi',
			priority: 3,
			tags: [],
			click_url: null,
			actions: [],
			sent_at_ms: null
		});
	});

	test('a payload without a body or with a wrong type is refused', () => {
		expect(() => decodePayload('{"title":"x"}')).toThrow('Missing field body');
		expect(() => decodePayload('{"body":"x","priority":"high"}')).toThrow('Expected an integer for priority');
		expect(() => decodePayload('{"body":"x","priority":2147483648}')).toThrow('Expected an integer for priority');
		expect(() => decodePayload('{"body":"x","tags":"a"}')).toThrow('Expected a list for tags');
		expect(() => decodePayload('{"body":"x","actions":[{"label":"a"}]}')).toThrow('Missing field url');
		expect(() => decodePayload('[]')).toThrow('Expected an object for payload');
		expect(() => decodePayload('not json')).toThrow('Decrypted data is not JSON');
	});

	test('characters json must escape are escaped as kotlin escapes them', () => {
		expect(encodePayload({ body: 'a"b\\c\n\t\u0001é' })).toContain(String.raw`"body":"a\"b\\c\n\t\u0001é"`);
	});
});

describe('vault json', () => {
	test('a topic without an icon or muted flag gets kotlin defaults', () => {
		const topic = { topic_id: 't', name: 'n', public_key: 'p', private_key: 's', created_at_ms: 1 };
		expect(encodeVault({ updated_at_ms: 2, topics: [topic] })).toBe(
			'{"version":1,"updated_at_ms":2,"topics":[{"topic_id":"t","name":"n","icon":"terminal","public_key":"p","private_key":"s","created_at_ms":1,"muted":false}]}'
		);
		expect(decodeVault('{"updated_at_ms":2}')).toEqual({ version: 1, updated_at_ms: 2, topics: [] });
	});

	test('a topic keeps its kind and webhook token only when the vault has them', () => {
		const topic = { topic_id: 't', name: 'n', public_key: 'p', private_key: 's', created_at_ms: 1 };
		const hook = { ...topic, kind: 'webhook', webhook_token: 'whsp_hook_x' };
		const json = encodeVault({ updated_at_ms: 2, topics: [hook] });
		expect(json).toContain('"muted":false,"kind":"webhook","webhook_token":"whsp_hook_x"}');
		expect(decodeVault(json).topics[0]).toEqual({ ...hook, icon: 'terminal', muted: false });
		expect(decodeVault(encodeVault({ updated_at_ms: 2, topics: [topic] })).topics[0]).not.toHaveProperty('kind');
		expect(() => decodeVault(json.replace('"whsp_hook_x"', '1'))).toThrow('Expected a string for webhook_token');
	});

	test('a topic is sealed unless it says webhook', () => {
		expect(topicKind({})).toBe('sealed');
		expect(topicKind({ kind: 'sealed' })).toBe('sealed');
		expect(topicKind({ kind: 'webhook' })).toBe('webhook');
		expect(topicKind({ kind: 'carrier-pigeon' })).toBe('sealed');
	});

	test('a vault without its update time is refused', () => {
		expect(() => decodeVault('{"topics":[]}')).toThrow('Missing field updated_at_ms');
	});

	test('a vault without a version is this version and one that is not a whole number is never written', () => {
		expect(vaultVersion({ updated_at_ms: 2 })).toBe(1);
		expect(vaultVersion({ version: 2 })).toBe(2);
		expect(vaultVersion({ version: '1' })).toBe(2 ** 31 - 1);
		expect(vaultVersion({ version: 1.5 })).toBe(2 ** 31 - 1);
		expect(isVaultEditable(decodeVault('{"updated_at_ms":2}'))).toBe(true);
		expect(isVaultEditable(decodeVault('{"version":2,"updated_at_ms":2}'))).toBe(false);
	});
});

describe('device bundle json', () => {
	test('a bundle missing a field is refused', () => {
		expect(() => decodeDeviceBundle('{"account_id":"a","email":"e","token":"t"}')).toThrow(
			'Missing field vault_data_key'
		);
	});
});
