// Serves build/ the way whsp-server's StaticFiles does: the file, then <path>.html, then <path>/index.html, and any other page
// path (no extension) gets the 200.html fallback that boots the app. Run by Playwright: `node e2e/serve.ts <port>`.
import { readFile, stat } from 'node:fs/promises';
import { createServer } from 'node:http';
import { extname, join } from 'node:path';

const ROOT = join(import.meta.dirname, '..', 'build');
const TYPES: Record<string, string> = {
	'.html': 'text/html; charset=utf-8',
	'.js': 'text/javascript',
	'.css': 'text/css',
	'.json': 'application/json',
	'.svg': 'image/svg+xml',
	'.png': 'image/png',
	'.xml': 'application/xml',
	'.txt': 'text/plain; charset=utf-8',
	'.woff2': 'font/woff2',
	'.woff': 'font/woff'
};

async function file(segments: string[]): Promise<string | undefined> {
	const path = join(ROOT, ...segments);
	const info = await stat(path).catch(() => undefined);
	return info?.isFile() === true ? path : undefined;
}

async function resolve(segments: string[]): Promise<string | undefined> {
	if (!segments.every((s) => s !== '' && !s.startsWith('.') && !s.includes('\\'))) return undefined;
	const last = segments.at(-1);
	if (last === undefined) return (await file(['index.html'])) ?? (await file(['200.html']));
	const exact = await file(segments);
	if (exact !== undefined || last.includes('.')) return exact;
	return (
		(await file([...segments.slice(0, -1), `${last}.html`])) ??
		(await file([...segments, 'index.html'])) ??
		(await file(['200.html']))
	);
}

const port = Number(process.argv[2] ?? '4173');
createServer((request, response) => {
	const { pathname } = new URL(request.url ?? '/', 'http://localhost');
	const segments = pathname
		.split('/')
		.filter((s) => s !== '')
		.map(decodeURIComponent);
	void resolve(segments).then(async (path) => {
		if (path === undefined) {
			response.writeHead(404).end('not found');
			return;
		}
		response.writeHead(200, { 'content-type': TYPES[extname(path)] ?? 'application/octet-stream' });
		response.end(await readFile(path));
	});
}).listen(port, 'localhost');
