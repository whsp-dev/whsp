#!/usr/bin/env node
// Writes the Lucide icons the Android app uses as Compose ImageVectors (mobile/shared/.../icons/Lucide.kt), from the same
// @lucide/svelte the web ships (web/node_modules, so `npm ci` in web/ first), drawn at whsp's 1.5 px stroke. One icon set, one
// version, both clients. The output is never edited by hand; to add an icon, add its Lucide name below and run the script. With
// --check it writes nothing and fails if the file is out of date.
import { mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import { dirname, relative, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const root = resolve(dirname(fileURLToPath(import.meta.url)), '..');
const lucide = resolve(root, 'web/node_modules/@lucide/svelte');
const outPath = resolve(root, 'mobile/shared/src/commonMain/kotlin/dev/whsp/ui/icons/Lucide.kt');
const check = process.argv.includes('--check');

// The icons, by the name the web imports them by (`@lucide/svelte/icons/<name>`).
const icons = [
	'arrow-left',
	'bell',
	'bell-off',
	'check',
	'chevron-down',
	'chevron-right',
	'chevron-up',
	'chevrons-down',
	'chevrons-up',
	'circle-alert',
	'circle-pause',
	'cloud-off',
	'copy',
	'external-link',
	'eye',
	'eye-off',
	'globe',
	'history',
	'hourglass',
	'inbox',
	'info',
	'loader-circle',
	'lock',
	'lock-open',
	'log-in',
	'monitor',
	'monitor-smartphone',
	'moon',
	'pencil',
	'plus',
	'repeat',
	'rotate-ccw',
	'search',
	'send',
	'settings',
	'share-2',
	'square',
	'sun',
	'terminal',
	'trash-2',
	'triangle-alert',
	'user-plus',
	'webhook',
	'x',
];

const version = JSON.parse(readFileSync(resolve(lucide, 'package.json'), 'utf8')).version;

// An icon's SVG nodes, following an alias (`trash-2` is `trash.svelte`) the way the web's import does.
function nodes(name) {
	const entry = readFileSync(resolve(lucide, `dist/icons/${name}.js`), 'utf8');
	const target = /from "\.\/([\w-]+)\.svelte"/.exec(entry)?.[1];
	if (target === undefined) throw new Error(`no component behind ${name}`);
	const svelte = readFileSync(resolve(lucide, `dist/icons/${target}.svelte`), 'utf8');
	const data = /__iconData = (\{.*\});/.exec(svelte)?.[1];
	if (data === undefined) throw new Error(`no icon data in ${target}.svelte`);
	return JSON.parse(data).node;
}

const n = (value) => Number.parseFloat(value ?? '0');

// Every SVG shape as path data, so Compose's PathParser draws them all.
function pathData([tag, attrs]) {
	switch (tag) {
		case 'path':
			return attrs.d;
		case 'line':
			return `M${attrs.x1} ${attrs.y1}L${attrs.x2} ${attrs.y2}`;
		case 'polyline':
		case 'polygon': {
			const points = attrs.points.trim().split(/[\s,]+/);
			const pairs = [];
			for (let i = 0; i < points.length; i += 2) pairs.push(`${points[i]} ${points[i + 1]}`);
			return `M${pairs.join('L')}${tag === 'polygon' ? 'Z' : ''}`;
		}
		case 'circle':
		case 'ellipse': {
			const [cx, cy] = [n(attrs.cx), n(attrs.cy)];
			const [rx, ry] = tag === 'circle' ? [n(attrs.r), n(attrs.r)] : [n(attrs.rx), n(attrs.ry)];
			return `M${cx - rx} ${cy}a${rx} ${ry} 0 1 0 ${2 * rx} 0a${rx} ${ry} 0 1 0 ${-2 * rx} 0`;
		}
		case 'rect': {
			const [x, y, w, h] = [n(attrs.x), n(attrs.y), n(attrs.width), n(attrs.height)];
			const r = Math.min(n(attrs.rx ?? attrs.ry), w / 2, h / 2);
			if (r === 0) return `M${x} ${y}h${w}v${h}h${-w}Z`;
			return (
				`M${x + r} ${y}h${w - 2 * r}a${r} ${r} 0 0 1 ${r} ${r}v${h - 2 * r}a${r} ${r} 0 0 1 ${-r} ${r}` +
				`h${-(w - 2 * r)}a${r} ${r} 0 0 1 ${-r} ${-r}v${-(h - 2 * r)}a${r} ${r} 0 0 1 ${r} ${-r}Z`
			);
		}
		default:
			throw new Error(`unsupported SVG element ${tag}`);
	}
}

const pascal = (name) =>
	name
		.split('-')
		.map((part) => part.charAt(0).toUpperCase() + part.slice(1))
		.join('');

const properties = icons.map((name) => {
	const paths = nodes(name).map((node) => `            "${pathData(node)}",`);
	return `    val ${pascal(name)}: ImageVector by lazy {
        icon(
            "${name}",
${paths.join('\n')}
        )
    }`;
});

const kotlin = `// Generated from @lucide/svelte ${version} by scripts/sync-icons.mjs. Do not edit by hand: add the icon to the script and run it.
package dev.whsp.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/**
 * The Lucide icons the app uses, the same version as the web's, drawn at whsp's 1.5 px stroke on Lucide's 24-unit grid (so 1 px at
 * 16 dp, as on the web). They're drawn in black: the Icon that shows one tints it with the content colour. Lucide's licence is in
 * composeResources/files/licences.
 */
object Lucide {
${properties.join('\n\n')}
}

private const val GRID = 24f
private const val STROKE = 1.5f

private fun icon(name: String, vararg paths: String): ImageVector = ImageVector
    .Builder(name = name, defaultWidth = GRID.dp, defaultHeight = GRID.dp, viewportWidth = GRID, viewportHeight = GRID)
    .apply {
        paths.forEach { data ->
            addPath(
                pathData = PathParser().parsePathString(data).toNodes(),
                stroke = SolidColor(Color.Black),
                strokeLineWidth = STROKE,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }
    }.build()
`;

const name = relative(root, outPath);
if (check) {
	let current = '';
	try {
		current = readFileSync(outPath, 'utf8');
	} catch {
		// Missing counts as out of date.
	}
	if (current !== kotlin) {
		console.log(`${name} is out of date: run node scripts/sync-icons.mjs`);
		process.exit(1);
	}
} else {
	mkdirSync(dirname(outPath), { recursive: true });
	writeFileSync(outPath, kotlin, 'utf8');
	console.log(`Wrote ${name}`);
}
