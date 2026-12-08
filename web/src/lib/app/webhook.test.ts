import { describe, expect, test } from 'vitest';
import {
	curlLines,
	exampleJson,
	homeAssistantConfig,
	homeAssistantName,
	singleQuoted,
	webhookUrl,
	webhookUrlShown
} from './webhook';

describe('webhook urls', () => {
	test('a url is the server then the hook route then the token', () => {
		expect(webhookUrl('https://whsp.dev', 'whsp_hook_abc')).toBe('https://whsp.dev/v1/hook/whsp_hook_abc');
	});

	test('a concealed url still shows the token prefix', () => {
		const url = webhookUrl('https://whsp.dev', 'whsp_hook_abc');
		expect(url.slice(0, webhookUrlShown('https://whsp.dev'))).toBe('https://whsp.dev/v1/hook/whsp_hook_');
	});
});

describe('ways to post', () => {
	test('the curl lines post the json with no content type', () => {
		const json = exampleJson('Hello from door', 'It came by webhook.');
		expect(json).toBe('{"title": "Hello from door", "body": "It came by webhook.", "priority": 4}');
		const lines = curlLines('https://whsp.dev/v1/hook/whsp_hook_a', json);
		expect(lines).toBe(`curl https://whsp.dev/v1/hook/whsp_hook_a \\\n  -d '${json}'`);
		expect(lines).not.toContain('Content-Type');
	});

	test('a quote in the message survives the shell and the json', () => {
		const json = exampleJson('Bob’s "door"', "it's open");
		expect(JSON.parse(json)).toEqual({ title: 'Bob’s "door"', body: "it's open", priority: 4 });
		expect(singleQuoted("it's")).toBe(`'it'\\''s'`);
	});

	test('home assistant gets a service name it accepts from any topic name', () => {
		expect(homeAssistantName('Front door')).toBe('whsp_front_door');
		expect(homeAssistantName('  Café-NAS!! ')).toBe('whsp_cafe_nas');
		expect(homeAssistantName('門')).toBe('whsp_topic');
	});

	test('the home assistant config posts the documented shape to the url', () => {
		expect(homeAssistantConfig('Front door', 'https://whsp.dev/v1/hook/whsp_hook_a')).toBe(
			[
				'rest_command:',
				'  whsp_front_door:',
				'    url: "https://whsp.dev/v1/hook/whsp_hook_a"',
				'    method: post',
				'    content_type: "application/json"',
				`    payload: '{{ {"title": title | default(""), "body": message | default("")} | to_json }}'`
			].join('\n')
		);
	});
});
