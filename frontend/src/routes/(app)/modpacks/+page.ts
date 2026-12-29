import { redirect } from '@sveltejs/kit';
import { api, show } from '#lib/api/client.ts';
import type { PageLoad } from './$types';

export const load: PageLoad = async ({ parent }) => {
	const { me } = await parent();
	if (!me.admin) {
		redirect(307, '/');
	}
	const [popular, sources] = await Promise.all([
		show(api.GET('/api/v1/catalog/modpacks')),
		show(api.GET('/api/v1/mod-sources'))
	]);
	return {
		popular,
		sources: sources.filter(({ connected }) => connected).map(({ source }) => source)
	};
};
