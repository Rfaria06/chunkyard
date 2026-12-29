import type { HandleClientError } from '@sveltejs/kit/hooks';
import { t } from '#lib/i18n/index.ts';

export const handleError: HandleClientError = ({ kind, error }) => {
	// Already a sentence for people, from the backend or from the API client.
	if (kind === 'app') {
		return;
	}
	if (kind === 'framework' && error.status === 404) {
		return { message: t.errors.notFound };
	}
	console.error(error);
	return { message: t.errors.unexpected };
};
