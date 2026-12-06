// See https://svelte.dev/docs/kit/types#app.d.ts for what these interfaces can hold.
declare global {
	// The public site's origin (`https://whsp.dev`), set at build time from WHSP_SITE_ORIGIN by vite.config.ts.
	const __WHSP_SITE_ORIGIN__: string;
	const __WHSP_VERSION__: string;

	namespace App {
		// interface Error {}
		// interface Locals {}
		// interface PageData {}
		// interface PageState {}
		// interface Platform {}
	}
}

export {};
