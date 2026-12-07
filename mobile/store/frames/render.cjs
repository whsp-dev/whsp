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
  'appstore duo': { width: 951, height: 669, scale: 3 }, // 2853 x 2007, iPhone Duo open, landscape
  'appstore header': { width: 1920, height: 823, scale: 2 }, // 3840 x 1646, the header in search results
  'appstore headertall': { width: 2622, height: 1475, scale: 2 }, // 5244 x 2950, the same, taller
};
const alerts = (device) => [`Private alerts on your\u00a0${device}.`, 'From your smart home, servers and scripts.'];
const urgent = ['Urgent looks urgent.', 'A full disk never looks like a finished backup.'];
const search = ['Search stays private.', 'What you search for never leaves your device.'];
const password = ['Your password stays yours.', 'It’s never sent to the server.'];
const themes = ['Light or dark.', 'Follows your system, or pick one in Settings.'];
// In store order: [screenshot, caption, theme, urgent].
const sets = {
  phone: [
    ['01-inbox', alerts('phone')],
    ['02-message', ['Only you can read them.', 'Encrypted end to end, opened on your devices.']],
    ['05-urgent-message', urgent, 'dark', true],
    ['04-high-and-up', ['See what matters first.', 'Show only important, unread or one topic.']],
    ['03-search', search],
    ['07-empty-inbox', ['Send with one line.', 'Add it to a script and get an alert when the job is done.']],
    ['06-sign-in', password],
    ['08-inbox-light', themes, 'light'],
  ],
  feature: [['01-inbox', alerts('phone')]],
  tablet: [
    ['01-two-pane', alerts('tablet')],
    ['02-urgent', urgent, 'dark', true],
    ['03-search', search],
    ['04-sign-in', password],
    ['05-light', themes, 'light'],
  ],
};
// The plain screenshots each frame shows: the iPhone shows the Android phone's.
// The images that are one of a kind, by the name each is saved under in its store's folder.
const single = { 'play feature': 'feature-graphic', 'appstore header': 'search-header-3840x1646', 'appstore headertall': 'search-header-5244x2950' };
sets.header = sets.headertall = sets.feature;
// The iPhone Duo shows the tablet's first three, the first captioned as a phone.
sets.duo = [['01-two-pane', alerts('phone')], ...sets.tablet.slice(1, 3)];
const shots = { 'appstore duo': 'duo', 'appstore header': 'phone', 'appstore headertall': 'phone', 'play feature': 'phone', 'play phone': 'phone', 'appstore phone': 'phone', 'play tablet': 'tablet', 'appstore tablet': 'ipad' };

(async () => {
  const browser = await chromium.launch();
  for (const [key, size] of Object.entries(canvas)) {
    const [storeName, form] = key.split(' ');
    const page = await browser.newPage({ viewport: { width: size.width, height: size.height }, deviceScaleFactor: size.scale });
    const out = path.join(store, 'framed', storeName, form);
    if (!single[key]) fs.mkdirSync(out, { recursive: true });
    for (const [i, [shot, [caption, sub], theme = 'dark', isUrgent = false]] of sets[form].entries()) {
      const spec = { store: storeName, form, theme, urgent: isUrgent, caption, sub, shot: `../screenshots/${shots[key]}/${shot}.png` };
      // A new hash alone doesn't reload the page, so the frame would keep the last spec: start each one from a blank page.
      await page.goto('about:blank');
      await page.goto(`file://${path.join(__dirname, 'frame.html')}#${encodeURIComponent(JSON.stringify(spec))}`);
      await page.evaluate(() => document.fonts.ready);
      await page.waitForFunction(() => [...document.images].every((img) => img.complete && img.naturalWidth > 0));
      const file = single[key] ? path.join(store, 'framed', storeName, `${single[key]}.png`) : path.join(out, `${String(i + 1).padStart(2, '0')}-${shot.replace(/^\d+-/, '')}.png`);
      await page.screenshot({ path: file, clip: { x: 0, y: 0, width: size.width, height: size.height } });
      console.log(path.relative(store, file));
    }
    await page.close();
  }
  await browser.close();
  // The Play icon: design/logo's 512 x 512 avatar (the launcher icon's look), re-saved with an alpha channel, as Play asks for a
  // 32-bit PNG (ImageMagick; Chromium drops the alpha of an opaque image).
  const icon = path.join(store, 'framed', 'play', 'icon-512.png');
  execFileSync('magick', [path.join(store, '../../design/logo/whsp-avatar-512.png'), '-alpha', 'on', '-define', 'png:color-type=6', icon]);
  console.log(path.relative(store, icon));
})();
