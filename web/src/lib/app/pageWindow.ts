// Which pages of a long list are near the screen (docs/MOBILE.md, decision 10): a page none of whose items is within a few screens
// is far, and the list can drop its plaintext; one coming back within reach is near, and is opened again. Every item of a page (or
// the one placeholder standing for a released page) is watched; a page is near while any of them is.

export interface PageWindowOptions {
	/** A page came within reach. */
	near: (key: number) => void;
	/** A page went out of reach: every item it has on screen is listed, to measure before it's released. */
	far: (key: number, items: readonly Element[]) => void;
	/** How far beyond the screen counts as near, as an `IntersectionObserver` root margin. */
	margin?: string;
}

export class PageWindow {
	readonly #options: PageWindowOptions;
	readonly #observer: IntersectionObserver | null;
	/** Each page's watched items, and which of them are near. */
	readonly #items = new Map<number, Set<Element>>();
	readonly #near = new Map<number, Set<Element>>();
	readonly #keys = new WeakMap<Element, number>();

	constructor(options: PageWindowOptions) {
		this.#options = options;
		this.#observer =
			typeof IntersectionObserver === 'undefined'
				? null
				: new IntersectionObserver((entries) => this.#seen(entries), { rootMargin: options.margin ?? '300% 0px' });
	}

	/** An attachment for an item of page [key]: watched while it's on the page. */
	watch(key: number): (element: Element) => () => void {
		return (element) => {
			this.#keys.set(element, key);
			this.#set(this.#items, key).add(element);
			this.#observer?.observe(element);
			return () => {
				this.#observer?.unobserve(element);
				this.#items.get(key)?.delete(element);
				this.#near.get(key)?.delete(element);
			};
		};
	}

	disconnect(): void {
		this.#observer?.disconnect();
		this.#items.clear();
		this.#near.clear();
	}

	#seen(entries: readonly IntersectionObserverEntry[]): void {
		const touched = new Map<number, boolean>();
		for (const entry of entries) {
			const key = this.#keys.get(entry.target);
			if (key === undefined) continue;
			const near = this.#set(this.#near, key);
			const wasNear = near.size > 0;
			if (entry.isIntersecting) near.add(entry.target);
			else near.delete(entry.target);
			if (!touched.has(key)) touched.set(key, wasNear);
		}
		for (const [key, wasNear] of touched) {
			const isNear = (this.#near.get(key)?.size ?? 0) > 0;
			if (isNear && !wasNear) this.#options.near(key);
			// Also a page first seen out of reach: one rendered far off (new messages on top while the reader is far below).
			if (!isNear) this.#options.far(key, [...(this.#items.get(key) ?? [])]);
		}
	}

	#set(map: Map<number, Set<Element>>, key: number): Set<Element> {
		let set = map.get(key);
		if (set === undefined) {
			set = new Set();
			map.set(key, set);
		}
		return set;
	}
}
