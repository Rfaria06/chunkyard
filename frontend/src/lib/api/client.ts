import { error, redirect } from '@sveltejs/kit';
import createClient from 'openapi-fetch';
import { t } from '#lib/i18n/index.ts';
import type { components, paths } from './schema.d.ts';

export type Me = components['schemas']['Me'];
export type Server = components['schemas']['Server'];
export type ServerOptions = components['schemas']['ServerOptions'];
export type ConsoleLine = components['schemas']['ConsoleLine'];
export type Backup = components['schemas']['Backup'];
export type BackupSettings = components['schemas']['BackupSettings'];
export type Job = components['schemas']['Job'];
export type ScheduledTask = components['schemas']['ScheduledTask'];
export type Attention = components['schemas']['Attention'];
export type JoinPage = components['schemas']['JoinPage'];
type ApiError = components['schemas']['ApiError'];

export const api = createClient<paths>({
	fetch: (request) => fetch(request).catch(() => error(503, t.errors.unreachable))
});

const wasSignedIn = 'chunkyard.signed-in';

type Answer<T> = Promise<{ data?: T; error?: ApiError; response: Response }>;

/** Unwraps an answer inside a `load` function. The backend writes its error sentences for people, so they are shown as they are. */
export async function show<T>(request: Answer<T>): Promise<T> {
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

/** Unwraps the answer to something a person asked for on a page. What went wrong is thrown as a sentence for them. */
export async function ask<T>(request: Answer<T>): Promise<T> {
	const {
		data,
		error: problem,
		response
	} = await request.catch(() => {
		throw new Error(t.errors.unreachable);
	});
	if (!response.ok) {
		throw new Error(problem?.message ?? t.errors.unexpected);
	}
	return data as T;
}

export async function signOut(): Promise<boolean> {
	const { response } = await api.DELETE('/api/v1/session');
	if (response.ok) {
		localStorage.removeItem(wasSignedIn);
		location.assign('/sign-in');
	}
	return response.ok;
}
