import { error, redirect } from '@sveltejs/kit';
import createClient from 'openapi-fetch';
import { t } from '#lib/i18n/index.ts';
import type { components, paths } from './schema.d.ts';

export type Me = components['schemas']['Me'];
type ApiError = components['schemas']['ApiError'];

export const api = createClient<paths>({
	fetch: (request) => fetch(request).catch(() => error(503, t.errors.unreachable))
});

const wasSignedIn = 'chunkyard.signed-in';

/** Unwraps an answer inside a `load` function. The backend writes its error sentences for people, so they are shown as they are. */
export async function show<T>(
	request: Promise<{ data?: T; error?: ApiError; response: Response }>
): Promise<T> {
	const { data, error: problem, response } = await request;
	if (response.status === 401) {
		return askToSignIn();
	}
	if (data === undefined) {
		error(response.status, problem?.message ?? t.errors.unexpected);
	}
	localStorage.setItem(wasSignedIn, 'true');
	return data;
}

/**
 * An expired session is renewed through the provider without a question, as people are usually still signed in
 * there. The mark is removed first, so a sign-in that keeps failing ends on the sign-in page and not in a loop.
 */
function askToSignIn(): Promise<never> {
	const to = `to=${encodeURIComponent(location.pathname)}`;
	if (localStorage.getItem(wasSignedIn)) {
		localStorage.removeItem(wasSignedIn);
		location.replace(`/login?${to}`);
		return new Promise(() => {});
	}
	redirect(307, `/sign-in?${to}`);
}

export async function signOut(): Promise<boolean> {
	const { response } = await api.DELETE('/api/v1/session');
	if (response.ok) {
		localStorage.removeItem(wasSignedIn);
		location.assign('/sign-in');
	}
	return response.ok;
}
