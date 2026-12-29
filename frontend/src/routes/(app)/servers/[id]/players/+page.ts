import { api, show } from '#lib/api/client.ts';
import type { PageLoad } from './$types';

export const load: PageLoad = async ({ params, depends }) => {
	depends('app:players');
	const path = { params: { path: { id: params.id } } };
	return { list: await show(api.GET('/api/v1/servers/{id}/players', path)) };
};
