import { navigating } from '$app/state';
import type { HandleClientError } from '@sveltejs/kit/hooks';
import { t } from '#lib/i18n/index.ts';

const loadedAgain = 'chunkyard.loaded-again';
/** In milliseconds. */
const pause = 500;
const patience = 10_000;

/** A part of the app did not arrive, for the same reasons as in the API client. */
let incomplete = false;
addEventListener('vite:preloadError', () => (incomplete = true));

export const handleError: HandleClientError = ({ kind, error, event }) => {
	// Already a sentence for people, from the backend or from the API client.
	if (kind === 'app') {
		return;
	}
	if (kind === 'framework' && error.status === 404) {
		return { message: t.errors.notFound };
	}
	if (incomplete) {
		incomplete = false;
		const asked = [navigating.to?.url.href, location.href].includes(event.url.href);
		if (!asked) {
			// The mouse is only over a link, and a click tries again.
			return { message: t.errors.unexpected };
		}
		if (Date.now() - Number(sessionStorage.getItem(loadedAgain)) > patience) {
			sessionStorage.setItem(loadedAgain, String(Date.now()));
			setTimeout(() => location.assign(event.url), pause);
			// Nothing is shown until then.
			return new Promise(() => {});
		}
	}
	console.error(error);
	return { message: t.errors.unexpected };
};
