import { webhookPath } from '$lib/api/client';
import { WhspProtocol } from '$lib/crypto';
import { m } from '$lib/paraglide/messages';

// What a webhook topic's card shows and copies (design/webhooks.md): its URL, and the two ways to post to it that need no
// whsp at all, a curl line and Home Assistant's `rest_command`. The JSON is the documented shape, nothing looser.

/** A token's fixed start, which a concealed URL still shows. */
export const WEBHOOK_TOKEN_PREFIX = WhspProtocol.HOOK_PREFIX;

/** The URL of webhook [token] on the server at [origin]: `<server>/v1/hook/<token>`. */
export function webhookUrl(origin: string, token: string): string {
	return origin + webhookPath(token);
}

/** How many characters of a webhook URL on [origin] stay shown while it's concealed: up to and including the token's prefix. */
export function webhookUrlShown(origin: string): number {
	return webhookUrl(origin, '').length + WEBHOOK_TOKEN_PREFIX.length;
}

/** The example message's JSON as the card shows it, spaced as a person would type it. */
export function exampleJson(title: string, body: string): string {
	return `{"title": ${JSON.stringify(title)}, "body": ${JSON.stringify(body)}, "priority": 4}`;
}

/** [text] as one shell word in single quotes, whatever it holds. */
export function singleQuoted(text: string): string {
	return `'${text.replaceAll("'", `'\\''`)}'`;
}

/**
 * The curl lines that post [json] to [url]. No Content-Type: curl's `-d` labels its body as a form, and the server takes a body
 * that is a JSON object as JSON whatever its label but `text/plain` (design/webhooks.md, Payload).
 */
export function curlLines(url: string, json: string): string {
	return `curl ${url} \\\n  -d ${singleQuoted(json)}`;
}

/** A name Home Assistant takes for a service: lower case letters, digits and underscores, from [topicName]. */
export function homeAssistantName(topicName: string): string {
	const slug = topicName
		.normalize('NFKD')
		.replaceAll(/[̀-ͯ]/g, '')
		.toLowerCase()
		.replaceAll(/[^a-z0-9]+/g, '_')
		.replaceAll(/^_+|_+$/g, '');
	return `whsp_${slug === '' ? 'topic' : slug}`;
}

/**
 * Home Assistant's `rest_command` that posts to [url], for `configuration.yaml`: an automation then calls it with a `title` and
 * a `message`, which `to_json` turns into the documented shape whatever they hold. Either may be left out: `to_json` refuses an
 * undefined value, so each defaults to blank, which the server reads as absent (a title alone, or a message alone).
 */
export function homeAssistantConfig(topicName: string, url: string): string {
	return [
		'rest_command:',
		`  ${homeAssistantName(topicName)}:`,
		`    url: "${url}"`,
		'    method: post',
		'    content_type: "application/json"',
		`    payload: '{{ {"title": title | default(""), "body": message | default("")} | to_json }}'`
	].join('\n');
}

/**
 * The line under New URL: with no URL on this device, how to get one (New URL, or a newer whsp where this vault is read only);
 * just after one was made, that the old one stopped; otherwise, that making one stops the old. Null on a read-only vault that has
 * its URL: New URL isn't there, so there is nothing to say.
 */
export function newUrlHint(state: { hasUrl: boolean; editable: boolean; rotated: boolean }): string | null {
	if (!state.hasUrl) return state.editable ? m.topic_webhook_url_missing() : m.topic_webhook_url_missing_read_only();
	if (!state.editable) return null;
	return state.rotated ? m.topic_webhook_new_url_done() : m.topic_webhook_new_url_note();
}
