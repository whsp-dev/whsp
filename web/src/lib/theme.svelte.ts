// The colour theme: the system's by default, or light or dark when the person picks one. The choice is kept in localStorage (it
// opens nothing) and shows as <html data-theme>, which the tokens and Tailwind's dark and light variants read. app.html sets it
// before the first paint with the same rules, so a page never flashes the wrong theme.

export type ThemeChoice = 'system' | 'light' | 'dark';
export type Theme = 'light' | 'dark';

export const THEME_KEY = 'whsp.theme';

/** The stored choice; anything else, a missing one included, follows the system. */
export function parseThemeChoice(stored: string | null): ThemeChoice {
	return stored === 'light' || stored === 'dark' ? stored : 'system';
}

/** The theme a choice shows. With no word from the system, dark: the look whsp is designed in first. */
export function resolveTheme(choice: ThemeChoice, systemPrefersLight: boolean): Theme {
	if (choice !== 'system') return choice;
	return systemPrefersLight ? 'light' : 'dark';
}

function read(): string | null {
	try {
		return localStorage.getItem(THEME_KEY);
	} catch {
		// Storage can be off (a locked-down browser); the system's theme is then the answer every time.
		return null;
	}
}

function write(choice: ThemeChoice) {
	try {
		if (choice === 'system') localStorage.removeItem(THEME_KEY);
		else localStorage.setItem(THEME_KEY, choice);
	} catch {
		// As above: the choice then lasts until the page closes.
	}
}

class ThemePreference {
	choice = $state<ThemeChoice>('system');
	#light: MediaQueryList | null = null;

	constructor() {
		if (typeof window === 'undefined') return;
		this.choice = parseThemeChoice(read());
		this.#light = matchMedia('(prefers-color-scheme: light)');
		this.#light.addEventListener('change', () => {
			this.#apply();
		});
		this.#apply();
	}

	set(choice: ThemeChoice) {
		this.choice = choice;
		write(choice);
		this.#apply();
	}

	#apply() {
		document.documentElement.dataset.theme = resolveTheme(this.choice, this.#light?.matches ?? false);
	}
}

export const theme = new ThemePreference();
