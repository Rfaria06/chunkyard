import { error } from '@sveltejs/kit';
import { api } from '#lib/api/client.ts';
import { t } from '#lib/i18n/index.ts';
import type { PageLoad } from './$types';

/** Not through `show`, because whoever opens a join link has no account to sign in with. */
export const load: PageLoad = async ({ params, depends }) => {
	depends('app:join');
	const {
		data,
		error: problem,
		response
	} = await api.GET('/api/v1/join/{key}', { params: { path: { key: params.key } } });
	return data ?? error(response.status, problem?.message ?? t.errors.unexpected);
};
