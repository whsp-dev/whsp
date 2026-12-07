// Frames the plain store screenshots (mobile/store/screenshots, drawn by StoreScreenshotTest) for both stores, phone and tablet,
// into mobile/store/framed/<store>/<form>/. Run from anywhere: node mobile/store/frames/render.cjs
const path = require('node:path');
const { execFileSync } = require('node:child_process');
const fs = require('node:fs');
const { chromium } = require(path.join(__dirname, '../../../web/node_modules/playwright'));

const store = path.join(__dirname, '..');
// Each store's canvas in CSS px and the scale to its pixels.
const canvas = {
  'play phone': { width: 360, height: 640, scale: 3 }, // 1080 x 1920
  'appstore phone': { width: 440, height: 956, scale: 3 }, // 1320 x 2868, iPhone 6.9"
  'play tablet': { width: 640, height: 360, scale: 4 }, // 2560 x 1440
  'appstore tablet': { width: 688, height: 516, scale: 4 }, // 2752 x 2064, iPad 13"
  'play feature': { width: 512, height: 250, scale: 2 }, // 1024 x 500, the feature graphic
  'play foldable': { width: 720, height: 800, scale: 3 }, // 2160 x 2400, an open Android foldable
  'appstore duo': { width: 951, height: 669, scale: 3 }, // 2853 x 2007, iPhone Duo open, landscape
  'appstore header': { width: 1920, height: 823, scale: 2 }, // 3840 x 1646, the header in search results
  'appstore headertall': { width: 2622, height: 1475, scale: 2 }, // 5244 x 2950, the same, taller
};
// In store order: [screenshot, caption's name in mobile/store/locales/<code>.json, theme, urgent].
const sets = {
  phone: [
    ['01-inbox', 'alertsPhone'],
    ['02-topics', 'topics'],
    ['03-topic', 'oneLine'],
    ['04-send-test', 'send'],
    ['05-urgent-message', 'urgent', 'dark', true],
    ['06-message', 'message'],
    ['07-search', 'search'],
    ['08-high-and-up', 'filter'],
    ['09-sign-in', 'password'],
    ['10-inbox-light', 'themes', 'light'],
  ],
  feature: [['01-inbox', 'alertsPhone']],
  tablet: [
    ['01-two-pane', 'alertsTablet'],
    ['02-topics', 'topicsPane'],
    ['03-send-test', 'send'],
    ['04-urgent', 'urgent', 'dark', true],
    ['05-search', 'search'],
    ['06-sign-in', 'password'],
    ['07-light', 'themes', 'light'],
  ],
};
// Google Play takes eight screenshots where the App Store takes ten: its phone set leaves these two out.
sets.playphone = sets.phone.filter(([shot]) => !['08-high-and-up', '09-sign-in'].includes(shot));
// A foldable and the iPhone Duo are phones: the tablet's screens, the first captioned as a phone's.
sets.foldable = [['01-two-pane', 'alertsPhone'], ...sets.tablet.slice(1)];
// The plain screenshots each frame shows: the iPhone shows the Android phone's.
// The images that are one of a kind, by the name each is saved under in its store's folder.
const single = { 'play feature': 'feature-graphic', 'appstore header': 'search-header-3840x1646', 'appstore headertall': 'search-header-5244x2950' };
sets.header = sets.headertall = sets.feature;
// The iPhone Duo shows the foldable's first three.
sets.duo = sets.foldable.slice(0, 3);
const shots = { 'play foldable': 'foldable', 'appstore duo': 'duo', 'appstore header': 'phone', 'appstore headertall': 'phone', 'play feature': 'phone', 'play phone': 'phone', 'appstore phone': 'phone', 'play tablet': 'tablet', 'appstore tablet': 'ipad' };

const localesFolder = path.join(store, 'locales');
const read = (file) => JSON.parse(fs.readFileSync(path.join(localesFolder, file), 'utf8'));
// The languages to render: those named on the command line, or every one with a file.
const wanted = process.argv.slice(2);
const locales = read('locales.json').filter((l) => (wanted.length ? wanted.includes(l.code) : fs.existsSync(path.join(localesFolder, `${l.code}.json`))));

(async () => {
  const browser = await chromium.launch();
  // Captions that only fit once set smaller, for a translator to shorten.
  const shrunk = [];
  for (const locale of locales) {
    const { captions } = read(`${locale.code}.json`);
    for (const [key, size] of Object.entries(canvas)) {
      const [storeName, form] = key.split(' ');
      const page = await browser.newPage({ viewport: { width: size.width, height: size.height }, deviceScaleFactor: size.scale });
      const home = path.join(store, 'framed', storeName, locale[storeName]);
      const out = single[key] ? home : path.join(home, form);
      if (!single[key]) fs.rmSync(out, { recursive: true, force: true });
      fs.mkdirSync(out, { recursive: true });
      for (const [i, [shot, name, theme = 'dark', isUrgent = false]] of sets[key === 'play phone' ? 'playphone' : form].entries()) {
        const [caption, sub] = captions[name];
        const spec = { store: storeName, form, lang: locale.tag, theme, urgent: isUrgent, sheet: shot.endsWith('send-test'), caption, sub, shot: `../screenshots/${locale.code}/${shots[key]}/${shot}.png` };
        // A new hash alone doesn't reload the page, so the frame would keep the last spec: start each one from a blank page.
        await page.goto('about:blank');
        await page.goto(`file://${path.join(__dirname, 'frame.html')}#${encodeURIComponent(JSON.stringify(spec))}`);
        await page.waitForFunction(() => document.body.dataset.fitted && [...document.images].every((img) => img.complete && img.naturalWidth > 0));
        const scale = Number(await page.evaluate(() => document.body.dataset.fitted));
        if (scale < 1) shrunk.push(`${locale.code} ${key} ${name} ${Math.round(scale * 100)}%`);
        const file = path.join(out, single[key] ? `${single[key]}.png` : `${String(i + 1).padStart(2, '0')}-${shot.replace(/^\d+-/, '')}.png`);
        await page.screenshot({ path: file, clip: { x: 0, y: 0, width: size.width, height: size.height } });
      }
      await page.close();
    }
    console.log(`rendered ${locale.code}`);
  }
  if (shrunk.length) console.log(`set smaller to fit:\n  ${shrunk.join('\n  ')}`);
  await browser.close();
  // The Play icon: design/logo's 512 x 512 avatar (the launcher icon's look), re-saved with an alpha channel, as Play asks for a
  // 32-bit PNG (ImageMagick; Chromium drops the alpha of an opaque image).
  const icon = path.join(store, 'framed', 'play', 'icon-512.png');
  execFileSync('magick', [path.join(store, '../../design/logo/whsp-avatar-512.png'), '-alpha', 'on', '-define', 'png:color-type=6', icon]);
  console.log(path.relative(store, icon));
})();
