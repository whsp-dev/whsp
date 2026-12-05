#!/usr/bin/env node
import { mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import { dirname, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const root = resolve(dirname(fileURLToPath(import.meta.url)), '..');
const tokens = JSON.parse(readFileSync(resolve(root, 'design/tokens.json'), 'utf8'));
const outPath = resolve(root, 'web/src/lib/styles/tokens.css');

function themeVars(scheme, mode) {
	const prio = tokens.priority[mode];
	return [
		`  color-scheme: ${mode};`,
		`  --bg-canvas: ${scheme.bgCanvas};`,
		`  --bg-surface: ${scheme.bgSurface};`,
		`  --bg-elevated: ${scheme.bgElevated};`,
		`  --bg-subtle: ${scheme.bgSubtle};`,
		`  --fg-primary: ${scheme.fgPrimary};`,
		`  --fg-muted: ${scheme.fgMuted};`,
		`  --fg-subtle: ${scheme.fgSubtle};`,
		`  --border-hairline: ${scheme.border};`,
		`  --border-strong: ${scheme.borderStrong};`,
		`  --accent-phosphor: ${scheme.accent};`,
		`  --accent-hover: ${scheme.accentHover};`,
		`  --accent-fg: ${scheme.accentFg};`,
		`  --accent-muted: ${scheme.accentMuted};`,
		`  --danger-color: ${scheme.danger};`,
		`  --warning-color: ${scheme.warning};`,
		`  --prio-1: ${prio.p1};`,
		`  --prio-2: ${prio.p2};`,
		`  --prio-3: ${prio.p3};`,
		`  --prio-4: ${prio.p4};`,
		`  --prio-5: ${prio.p5};`,
		`  /* shadcn-svelte semantic CSS variables */`,
		`  --background: ${scheme.bgCanvas};`,
		`  --foreground: ${scheme.fgPrimary};`,
		`  --card: ${scheme.bgSurface};`,
		`  --card-foreground: ${scheme.fgPrimary};`,
		`  --popover: ${scheme.bgElevated};`,
		`  --popover-foreground: ${scheme.fgPrimary};`,
		`  --primary: ${scheme.accent};`,
		`  --primary-foreground: ${scheme.accentFg};`,
		`  --secondary: ${scheme.bgElevated};`,
		`  --secondary-foreground: ${scheme.fgPrimary};`,
		`  --muted: ${scheme.bgSubtle};`,
		`  --muted-foreground: ${scheme.fgMuted};`,
		`  --accent: ${scheme.accentMuted};`,
		`  --accent-foreground: ${scheme.fgPrimary};`,
		`  --destructive: ${scheme.danger};`,
		`  --destructive-foreground: #ffffff;`,
		`  --border: ${scheme.border};`,
		`  --input: ${scheme.borderStrong};`,
		`  --ring: ${scheme.accent};`,
	].join('\n');
}

const css = `/* Generated from design/tokens.json via scripts/sync-tokens.mjs. Do not edit by hand. */

:root {
  --radius: ${tokens.geometry.radius};
  --border-width: ${tokens.geometry.borderWidth};
  --font-mono-stack: ${tokens.fonts.mono};
  --font-sans-stack: ${tokens.fonts.sans};
}

:root,
[data-theme="dark"] {
${themeVars(tokens.dark, 'dark')}
}

[data-theme="light"] {
${themeVars(tokens.light, 'light')}
}
`;

mkdirSync(dirname(outPath), { recursive: true });
writeFileSync(outPath, css, 'utf8');
console.log(`Wrote ${outPath}`);
