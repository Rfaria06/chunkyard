import { redirect } from '@sveltejs/kit';
import { api, show } from '#lib/api/client.ts';
import type { PageLoad } from './$types';

export const load: PageLoad = async ({ params, parent, depends }) => {
	depends('app:mods');
	const { server, mods } = await parent();
	if (server.kind === 'VANILLA') {
		redirect(307, `/servers/${params.id}`);
	}
	return {
		// Asked again if the layout went on without them, because then the answer says why.
		list:
			mods ??
			(await show(api.GET('/api/v1/servers/{id}/mods', { params: { path: { id: params.id } } })))
	};
};
