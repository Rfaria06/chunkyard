import { error, redirect } from '@sveltejs/kit';
import createClient from 'openapi-fetch';
import { t } from '#lib/i18n/index.ts';
import type { components, paths } from './schema.d.ts';

export type Me = components['schemas']['Me'];
export type Server = components['schemas']['Server'];
export type ServerDay = components['schemas']['ServerDay'];
export type ServerOptions = components['schemas']['ServerOptions'];
export type ConsoleLine = components['schemas']['ConsoleLine'];
export type Backup = components['schemas']['Backup'];
export type BackupSettings = components['schemas']['BackupSettings'];
export type Job = components['schemas']['Job'];
export type ScheduledTask = components['schemas']['ScheduledTask'];
export type Attention = components['schemas']['Attention'];
export type JoinPage = components['schemas']['JoinPage'];
export type Players = components['schemas']['Players'];
export type Player = components['schemas']['Player'];
export type MinecraftPlayer = components['schemas']['MinecraftPlayer'];
export type Setting = components['schemas']['ServerSetting'];
export type SettingChange = components['schemas']['SettingChange'];
export type World = components['schemas']['World'];
export type Mods = components['schemas']['Mods'];
export type Mod = components['schemas']['Mod'];
export type ModOffer = components['schemas']['ModOffer'];
export type FileEntry = components['schemas']['FileEntry'];
export type TextFile = components['schemas']['TextFile'];
export type Upgrades = components['schemas']['Upgrades'];
export type NextVersion = components['schemas']['NextVersion'];
export type ModFit = components['schemas']['ModFit'];
export type Source = components['schemas']['Source'];
export type ModpackOffer = components['schemas']['ModpackOffer'];
export type ServerModpack = components['schemas']['ServerModpack'];
export type ModpackCheck = components['schemas']['ModpackCheck'];
export type ModCheck = components['schemas']['ModCheck'];
export type ModSource = components['schemas']['ModSource'];
export type FoundServer = components['schemas']['FoundServer'];
export type Friend = components['schemas']['Friend'];
export type Person = components['schemas']['Person'];
export type Activity = components['schemas']['Activity'];
export type ArchivedServer = components['schemas']['ArchivedServer'];
export type Connection = components['schemas']['Connection'];
export type Readiness = components['schemas']['Readiness'];
type ApiError = components['schemas']['ApiError'];

/** How long to wait before asking again, in milliseconds. */
const pauses = [300, 1000];

export const api = createClient<paths>({ fetch: fetchPatiently });

/**
 * A browser gives up on everything it is loading when the network changes. On Linux, that also happens with every new
 * server on the same computer, as each gets a network of its own. Only reading can be done again without a second thought.
 */
async function fetchPatiently(request: Request) {
	for (const pause of request.method === 'GET' ? pauses : []) {
		try {
			return await fetch(request);
		} catch {
			await new Promise((resolve) => setTimeout(resolve, pause));
		}
	}
	return fetch(request).catch(() => error(503, t.errors.unreachable));
}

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

/** Something that a person asked for and did not get. The message is a sentence for them. */
export class Refusal extends Error {
	constructor(
		message: string,
		readonly code?: string
	) {
		super(message);
	}
}

/** Unwraps the answer to something a person asked for on a page. What went wrong is thrown as a {@link Refusal}. */
export async function ask<T>(request: Answer<T>): Promise<T> {
	const {
		data,
		error: problem,
		response
	} = await request.catch(() => {
		throw new Refusal(t.errors.unreachable);
	});
	if (!response.ok) {
		throw new Refusal(problem?.message ?? t.errors.unexpected, problem?.code);
	}
	return data as T;
}

/** Sends a file and tells how far it is, in percent, which `fetch` cannot do. */
export function upload<T>(
	path: string,
	type: 'application/zip' | 'application/java-archive' | 'application/octet-stream',
	file: File,
	progress: (percent: number) => void
) {
	return new Promise<T>((resolve, reject) => {
		const request = new XMLHttpRequest();
		const fail = (message?: string) => reject(new Refusal(message ?? t.errors.unexpected));
		request.open('POST', path);
		request.setRequestHeader('Content-Type', type);
		request.responseType = 'json';
		request.upload.onprogress = ({ loaded, total }) => progress(Math.floor((loaded * 100) / total));
		request.onerror = () => fail(t.errors.unreachable);
		request.onload = () =>
			request.status < 300
				? resolve(request.response as T)
				: fail((request.response as ApiError | null)?.message);
		request.send(file);
	});
}

export async function signOut(): Promise<boolean> {
	const { response } = await api.DELETE('/api/v1/session');
	if (response.ok) {
		localStorage.removeItem(wasSignedIn);
		location.assign('/sign-in');
	}
	return response.ok;
}
