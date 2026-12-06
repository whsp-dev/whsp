import { mkdtempSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { describe, expect, it } from 'vitest';
import { cssImports, packageNotice, packageOf, renderNotices } from './thirdPartyLicences';

describe('packageOf', () => {
	it('names the package a module in node_modules comes from', () => {
		expect(packageOf('/w/web/node_modules/svelte/src/internal/client/index.js')).toEqual({
			name: 'svelte',
			dir: '/w/web/node_modules/svelte'
		});
		expect(packageOf('/w/web/node_modules/@lucide/svelte/dist/icons/x.svelte?v=1')).toEqual({
			name: '@lucide/svelte',
			dir: '/w/web/node_modules/@lucide/svelte'
		});
	});

	it('takes the innermost package of a nested node_modules', () => {
		expect(packageOf('\0/w/web/node_modules/bits-ui/node_modules/runed/dist/index.js')?.name).toBe('runed');
	});

	it('gives the app its own modules back as no package', () => {
		expect(packageOf('/w/web/src/lib/components/ui/button/button.svelte')).toBeUndefined();
		expect(packageOf('/w/web/node_modules/@scope')).toBeUndefined();
	});
});

describe('cssImports', () => {
	it('lists the packages a stylesheet imports by name and not its own files', () => {
		const css = "@import 'tailwindcss';\n@import \"@fontsource-variable/inter\";\n@import './lib/styles/tokens.css';";
		expect(cssImports(css)).toEqual(['tailwindcss', '@fontsource-variable/inter']);
	});
});

describe('renderNotices', () => {
	it('lists every notice by name before the licence texts', () => {
		const text = renderNotices([
			{ name: 'zeta', version: '2.0.0', licence: 'ISC', text: 'ISC text' },
			{ name: 'alpha', version: '', licence: 'MIT', note: 'copied into the app', text: 'MIT text' }
		]);
		const list = text.indexOf('  alpha (MIT): copied into the app');
		expect(list).toBeGreaterThan(0);
		expect(text.indexOf('  zeta 2.0.0 (ISC)')).toBeGreaterThan(list);
		expect(text.indexOf('MIT text')).toBeGreaterThan(text.indexOf('  zeta 2.0.0 (ISC)'));
		expect(text.indexOf('ISC text')).toBeGreaterThan(text.indexOf('MIT text'));
	});
});

describe('packageNotice', () => {
	it('reads a package name version licence and licence file', () => {
		const dir = mkdtempSync(join(tmpdir(), 'whsp-licences-'));
		try {
			writeFileSync(join(dir, 'package.json'), JSON.stringify({ name: 'acme', version: '1.2.3', license: 'MIT' }));
			writeFileSync(join(dir, 'LICENSE.md'), 'Copyright acme');
			expect(packageNotice(dir)).toEqual({ name: 'acme', version: '1.2.3', licence: 'MIT', text: 'Copyright acme' });
		} finally {
			rmSync(dir, { recursive: true, force: true });
		}
	});

	it('fails for a package without a licence file', () => {
		const dir = mkdtempSync(join(tmpdir(), 'whsp-licences-'));
		try {
			writeFileSync(join(dir, 'package.json'), JSON.stringify({ name: 'acme', version: '1.2.3', license: 'MIT' }));
			expect(() => packageNotice(dir)).toThrow(/acme has no licence file/);
		} finally {
			rmSync(dir, { recursive: true, force: true });
		}
	});
});
