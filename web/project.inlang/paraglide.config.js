// The compiler's options, read by both the Vite plugin (dev, build, Vitest) and `npm run i18n` (the types svelte-check needs).
export default {
	outdir: './src/lib/paraglide',
	emitTsDeclarations: true,
	// A file per message rather than Vite's virtual modules: the service worker (src/service-worker/), which SvelteKit builds
	// without this project's Vite plugins, shows notifications in these words too.
	outputStructure: 'message-modules',
	// One locale for now, British English (the copy spells it so): the browser's languages, then en-GB. Nothing is stored
	// (no `localStorage` or `cookie` strategy) until there's a choice to remember. A second locale also needs the prerendered
	// site (/, /privacy, /terms) to put the locale in its URLs, or it hydrates English pages in another language: PLAN.md W15.
	strategy: ['preferredLanguage', 'baseLocale']
};
