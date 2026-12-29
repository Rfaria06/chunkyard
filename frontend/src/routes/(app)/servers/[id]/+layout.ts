import { api, show } from '#lib/api/client.ts';
import type { LayoutLoad } from './$types';

export const load: LayoutLoad = async ({ params, depends }) => {
	depends('app:mods');
	const path = { params: { path: { id: params.id } } };
	const server = await show(api.GET('/api/v1/servers/{id}', path));
	if (server.kind === 'VANILLA') {
		return { server };
	}
	// The other pages are worth showing without them.
	const { data } = await api.GET('/api/v1/servers/{id}/mods', path);
	return { server, mods: data };
};
