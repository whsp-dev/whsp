import { m } from '$lib/paraglide/messages';

// The services a webhook topic's Service tab sets up (design/webhook-templates.html): each sends its own JSON, which the server
// reads when the URL names its template (docs/PROTOCOL.md §3, Templates). The names, and the words of each service's own screens
// and settings (`ui`), stay as the service shows them; the sentences around them are translated.

/**
 * A step of a service's setup: a sentence naming something on the service's own screens or in its settings (`ui`, shown as the
 * service has it), or a sentence alone.
 */
export type ServiceStep = { message: typeof m.topic_service_github_step_1; ui: string } | { text: () => string };

export interface Service {
	/** The template's name on the URL: `?template=<template>`. */
	template: string;
	name: string;
	about: () => string;
	steps: readonly ServiceStep[];
}

const plain = (text: () => string): ServiceStep => ({ text });

export const SERVICES: readonly Service[] = [
	{
		template: 'github',
		name: 'GitHub',
		about: m.topic_service_github_about,
		steps: [
			{ message: m.topic_service_github_step_1, ui: 'Settings → Webhooks → Add webhook' },
			{ message: m.topic_service_github_step_2, ui: 'Payload URL' },
			{ message: m.topic_service_github_step_3, ui: 'Add webhook' }
		]
	},
	{
		template: 'grafana',
		name: 'Grafana',
		about: m.topic_service_grafana_about,
		steps: [
			{ message: m.topic_service_grafana_step_1, ui: 'Alerting → Contact points → Add contact point' },
			{ message: m.topic_service_grafana_step_2, ui: 'Webhook' },
			plain(m.topic_service_grafana_step_3)
		]
	},
	{
		template: 'alertmanager',
		name: 'Alertmanager',
		about: m.topic_service_alertmanager_about,
		steps: [
			{ message: m.topic_service_alertmanager_step_1, ui: 'webhook_configs' },
			{ message: m.topic_service_alertmanager_step_2, ui: 'url' },
			plain(m.topic_service_alertmanager_step_3)
		]
	},
	{
		template: 'servarr',
		name: 'Sonarr / Radarr',
		about: m.topic_service_servarr_about,
		steps: [
			{ message: m.topic_service_servarr_step_1, ui: 'Settings → Connect → + → Webhook' },
			{ message: m.topic_service_servarr_step_2, ui: 'POST' },
			plain(m.topic_service_servarr_step_3)
		]
	},
	{
		template: 'diun',
		name: 'Diun',
		about: m.topic_service_diun_about,
		steps: [
			{ message: m.topic_service_diun_step_1, ui: 'notif' },
			{ message: m.topic_service_diun_step_2, ui: 'endpoint' },
			plain(m.topic_service_diun_step_3)
		]
	},
	{
		template: 'netdata',
		name: 'Netdata',
		about: m.topic_service_netdata_about,
		steps: [
			{ message: m.topic_service_netdata_step_1, ui: 'Alerts & Notifications → Notification Methods' },
			{ message: m.topic_service_netdata_step_2, ui: 'Webhook' },
			plain(m.topic_service_netdata_step_3)
		]
	}
];

/** The webhook URL [url] for [service]: the same URL, naming its template. */
export function serviceUrl(url: string, service: Service): string {
	return `${url}?template=${service.template}`;
}
