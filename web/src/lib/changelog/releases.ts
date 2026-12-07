// Generated from changelog/ by scripts/sync-changelog.mjs. Do not edit by hand: change the JSON and run the script.
export type ChangeKind = 'new' | 'better' | 'fixed';

export interface Change {
	readonly id: string;
	readonly kind: ChangeKind;
	readonly notable: boolean;
}

export interface Release {
	/** The release, named by its date: the web has no version a person sees. */
	readonly id: string;
	readonly date: string;
	readonly changes: readonly Change[];
}

/** The web's releases, newest first. */
export const RELEASES: readonly Release[] = [];

/** Each change's sentence, by locale: every locale has every one. */
export const SENTENCES: Readonly<Record<string, Readonly<Record<string, string>>>> = {
	'en-GB': {},
	'de': {},
	'fr': {},
	'es': {},
	'pt-BR': {},
	'it': {},
	'nl': {},
	'pl': {},
	'tr': {},
	'ru': {},
	'uk': {},
	'ja': {},
	'ko': {},
	'zh-Hans': {},
};
