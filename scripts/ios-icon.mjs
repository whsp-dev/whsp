#!/usr/bin/env node
// Writes the iPhone app's icon (mobile/iosApp/Whsp/Assets.xcassets/AppIcon.appiconset/AppIcon.png) from the master SVG,
// design/logo/whsp-icon.svg: the mark on the dark canvas, as Android's adaptive icon draws it. One 1024 px square, opaque, as the
// App Store asks; iOS rounds the corners and scales it for every place it's shown. Drawn by the Chromium the web's browser tests
// use (web/node_modules, so `npm ci` and `npx playwright install chromium` in web/ first), which renders the SVG's gradient as the
// browsers do. Run it again after changing the SVG; the PNG is never edited by hand.
import { readFileSync } from 'node:fs';
import { createRequire } from 'node:module';
import { dirname, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const root = resolve(dirname(fileURLToPath(import.meta.url)), '..');
const { chromium } = createRequire(resolve(root, 'web/package.json'))('playwright');
const svg = readFileSync(resolve(root, 'design/logo/whsp-icon.svg'), 'utf8');
const outPath = resolve(root, 'mobile/iosApp/Whsp/Assets.xcassets/AppIcon.appiconset/AppIcon.png');
const size = 1024;

const browser = await chromium.launch();
try {
	const page = await browser.newPage({ viewport: { width: size, height: size }, deviceScaleFactor: 1 });
	const sized = svg.replace('<svg ', `<svg width="${size}" height="${size}" `);
	await page.setContent(`<html><body style="margin:0;background:#030604">${sized}</body></html>`);
	await page.screenshot({ path: outPath, omitBackground: false, clip: { x: 0, y: 0, width: size, height: size } });
} finally {
	await browser.close();
}
console.log(`wrote ${outPath.slice(root.length + 1)}`);
