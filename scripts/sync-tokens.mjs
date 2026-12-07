#!/usr/bin/env node
// Writes design/tokens.json out for both clients: web/src/lib/styles/tokens.css (CSS variables, and the type and spacing scale as
// Tailwind theme variables), the Android app's mobile/shared/.../theme/Tokens.kt (the same values as Compose types) and the few
// colours Android's own XML needs before Compose draws (mobile/androidApp/.../values/tokens.xml: the window and the launcher
// icon). One edit to the JSON changes them all; no output is edited by hand. With --check it writes nothing and fails if either is out of date.
import { mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import { dirname, relative, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const root = resolve(dirname(fileURLToPath(import.meta.url)), '..');
const tokens = JSON.parse(readFileSync(resolve(root, 'design/tokens.json'), 'utf8'));
const cssPath = resolve(root, 'web/src/lib/styles/tokens.css');
const kotlinPath = resolve(root, 'mobile/shared/src/commonMain/kotlin/dev/whsp/ui/theme/Tokens.kt');
const xmlPath = resolve(root, 'mobile/androidApp/src/main/res/values/tokens.xml');
const check = process.argv.includes('--check');

// ---- CSS ----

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
		`  --fg-quiet: ${scheme.fgQuiet};`,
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

const rem = (value) => Number.parseFloat(value);

// Tailwind's own theme variables, so `text-sm`, `p-3`, `tracking-wide` and `font-medium` take their values from here.
function scaleVars() {
	const text = Object.entries(tokens.text).flatMap(([step, { size, lineHeight }]) => [
		`  --text-${step}: ${size};`,
		`  --text-${step}--line-height: calc(${rem(lineHeight)} / ${rem(size)});`,
	]);
	return [
		`  --spacing: ${tokens.spacing};`,
		...text,
		...Object.entries(tokens.leading).map(([name, value]) => `  --leading-${name}: ${value};`),
		...Object.entries(tokens.tracking).map(([name, value]) => `  --tracking-${name}: ${value};`),
		...Object.entries(tokens.fontWeight).map(([name, value]) => `  --font-weight-${name}: ${value};`),
	].join('\n');
}

const css = `/* Generated from design/tokens.json via scripts/sync-tokens.mjs. Do not edit by hand. */

@theme {
${scaleVars()}
}

:root {
  --radius: ${tokens.geometry.radius};
  --border-width: ${tokens.geometry.borderWidth};
  --accent-width: ${tokens.geometry.accentWidth};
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

// ---- Kotlin ----

// A CSS pixel is a density-independent pixel, and a rem is 16 of them.
const px = (value) => {
	if (value.endsWith('rem')) return rem(value) * 16;
	if (value.endsWith('px')) return Number.parseFloat(value);
	throw new Error(`no pixel value for ${value}`);
};
const num = (n) => (Number.isInteger(n) ? String(n) : String(Number(n.toFixed(4))));
const em = (value) => {
	const n = Number.parseFloat(value);
	return n < 0 ? `(${num(n)}).em` : `${num(n)}.em`;
};
const color = (hex) => `Color(0xFF${hex.slice(1).toUpperCase()})`;
// Kotlin names: `2xl` becomes `xl2`.
const kotlinStep = (step) => step.replace(/^(\d+)(\w+)$/, '$2$1');

// The spacing steps the app names, as multiples of the web's spacing unit: Tailwind's `p-3` is `WhspSpacing.three`.
const spacingSteps = [
	['half', 0.5],
	['one', 1],
	['oneHalf', 1.5],
	['two', 2],
	['twoHalf', 2.5],
	['three', 3],
	['threeHalf', 3.5],
	['four', 4],
	['five', 5],
	['six', 6],
	['seven', 7],
	['eight', 8],
	['nine', 9],
	['ten', 10],
	['twelve', 12],
	['fourteen', 14],
	['sixteen', 16],
];

function colourClass() {
	const names = Object.keys(tokens.dark);
	const prio = Object.keys(tokens.priority.dark);
	const fields = [...names.map((n) => `    val ${n}: Color,`), ...prio.map((p) => `    val prio${p.slice(1)}: Color,`)];
	return `/** One theme's colours: \`dark\` or \`light\` in design/tokens.json, then its \`priority\` colours (prio1 to prio5). */
@Immutable
data class WhspColors(
${fields.join('\n')}
)`;
}

function colourValues(name, mode) {
	const scheme = tokens[mode];
	const prio = tokens.priority[mode];
	const args = [
		...Object.entries(scheme).map(([k, v]) => `        ${k} = ${color(v)},`),
		...Object.entries(prio).map(([k, v]) => `        prio${k.slice(1)} = ${color(v)},`),
	];
	return `internal val ${name} =
    WhspColors(
${args.join('\n')}
    )`;
}

const kotlin = `// Generated from design/tokens.json by scripts/sync-tokens.mjs. Do not edit by hand: change the JSON and run the script.
package dev.whsp.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

${colourClass()}

${colourValues('DarkColors', 'dark')}

${colourValues('LightColors', 'light')}

/** \`geometry\`: square corners, the hairline border and the accent rule. */
object WhspGeometry {
    val radius: Dp = ${num(px(tokens.geometry.radius))}.dp
    val borderWidth: Dp = ${num(px(tokens.geometry.borderWidth))}.dp
    val accentWidth: Dp = ${num(px(tokens.geometry.accentWidth))}.dp
}

/** \`spacing\`, the web's spacing unit, in the steps the app uses: Tailwind's \`p-3\` is \`three\`. */
object WhspSpacing {
${spacingSteps.map(([name, n]) => `    val ${name}: Dp = ${num(n * px(tokens.spacing))}.dp`).join('\n')}
}

/** A step of the type scale: its size and line height. */
@Immutable
data class WhspTextStep(val size: TextUnit, val lineHeight: TextUnit)

/** \`text\`, the type scale: Tailwind's \`text-sm\` is \`sm\`, \`text-2xl\` is \`xl2\`. */
object WhspTextScale {
${Object.entries(tokens.text)
	.map(([step, { size, lineHeight }]) => `    val ${kotlinStep(step)} = WhspTextStep(${num(px(size))}.sp, ${num(px(lineHeight))}.sp)`)
	.join('\n')}
}

/** \`leading\`: line heights relative to the text's size. */
object WhspLeading {
${Object.entries(tokens.leading)
	.map(([name, value]) => `    val ${name}: TextUnit = ${em(value)}`)
	.join('\n')}
}

/** \`tracking\`: letter spacing relative to the text's size. */
object WhspTracking {
${Object.entries(tokens.tracking)
	.map(([name, value]) => `    val ${name}: TextUnit = ${em(value)}`)
	.join('\n')}
}

/** \`fontWeight\`. */
object WhspFontWeight {
${Object.entries(tokens.fontWeight)
	.map(([name, value]) => `    val ${name} = FontWeight(${value})`)
	.join('\n')}
}
`;

// ---- Android resources ----

/** `#rrggbb` with an alpha in front, as Android's colour resources take it. */
function withAlpha(hex, alpha) {
	return `#${Math.round(alpha * 255)
		.toString(16)
		.padStart(2, '0')}${hex.slice(1)}`;
}

const xml = `<?xml version="1.0" encoding="utf-8"?>
<!-- Generated by scripts/sync-tokens.mjs from design/tokens.json. Do not edit. -->
<resources>
    <!-- The window behind the first frame, in each theme (values/colors.xml and values-night/colors.xml pick one). -->
    <color name="token_light_bg_canvas">${tokens.light.bgCanvas}</color>
    <color name="token_dark_bg_canvas">${tokens.dark.bgCanvas}</color>
    <!-- The launcher icon: the dark canvas behind the mark in the dark accent, fading to 45 % as design/logo/whsp-mark-dark.svg. -->
    <color name="token_dark_accent">${tokens.dark.accent}</color>
    <color name="token_dark_accent_fade">${withAlpha(tokens.dark.accent, 0.45)}</color>
</resources>
`;

let stale = false;
for (const [path, content] of [
	[cssPath, css],
	[kotlinPath, kotlin],
	[xmlPath, xml],
]) {
	const name = relative(root, path);
	if (check) {
		let current = '';
		try {
			current = readFileSync(path, 'utf8');
		} catch {
			// Missing counts as out of date.
		}
		if (current !== content) {
			console.log(`${name} is out of date: run node scripts/sync-tokens.mjs`);
			stale = true;
		}
	} else {
		mkdirSync(dirname(path), { recursive: true });
		writeFileSync(path, content, 'utf8');
		console.log(`Wrote ${name}`);
	}
}
process.exit(stale ? 1 : 0);
