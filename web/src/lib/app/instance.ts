import { ApiClient } from '$lib/api/client';
import { localEmailMemory, Session } from './session.svelte';

/** The client for the origin the app was served from. */
export const api = new ApiClient();

/** The page's one session, made when /app first loads; a reload makes a new one, locked if an email is remembered. */
export const session = new Session({ api, remembered: localEmailMemory() });
