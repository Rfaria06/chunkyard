import { api, show } from '#lib/api/client.ts';
import type { LayoutLoad } from './$types';

export const load: LayoutLoad = async ({ params }) => ({
	server: await show(api.GET('/api/v1/servers/{id}', { params: { path: { id: params.id } } }))
});
