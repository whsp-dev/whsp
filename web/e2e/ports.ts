// Where the browser tests find their servers. E2E_PORT and E2E_APP_PORT give a second run its own.

/** e2e/serve.ts: build/ served the way whsp-server serves it, for the site's pages. */
export const SITE_PORT = Number(process.env.E2E_PORT ?? '4173');

/** e2e/whsp-server.ts: a real whsp-server serving build/, for /app. */
export const APP_PORT = Number(process.env.E2E_APP_PORT ?? '4174');
export const APP_URL = `http://127.0.0.1:${APP_PORT}`;

/** The account e2e/whsp-server.ts names as its admin (`WHSP_ADMIN_EMAIL`), the one that may open /app/admin. */
export const ADMIN_EMAIL = 'admin@example.com';

/** The Stripe webhook secret e2e/whsp-server.ts gives the server (`WHSP_STRIPE_WEBHOOK_SECRET`), which the tests sign events with. */
export const STRIPE_WEBHOOK_SECRET = 'whsec_e2e_not_a_secret';
