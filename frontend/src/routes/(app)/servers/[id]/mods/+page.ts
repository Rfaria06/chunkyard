import { redirect } from '@sveltejs/kit';
import { api, show } from '#lib/api/client.ts';
import type { PageLoad } from './$types';

export const load: PageLoad = async ({ params, parent, depends }) => {
	depends('app:mods');
	const { server, mods, me } = await parent();
	if (server.kind === 'VANILLA') {
		redirect(307, `/servers/${params.id}`);
	}
	const path = { params: { path: { id: params.id } } };
	const [modpack, sources] = await Promise.all([
		api.GET('/api/v1/servers/{id}/modpack', path),
		// Only for whoever looks for something new.
		me.admin ? show(api.GET('/api/v1/mod-sources')) : []
	]);
	return {
		// There is none if somebody has chosen the mods one by one.
		modpack: modpack.data,
		// CurseForge has no plugins that Chunkyard could tell apart.
		sources: sources
			.filter(
				({ source, connected }) => connected && (source === 'MODRINTH' || server.kind !== 'PAPER')
			)
			.map(({ source }) => source),
		// Asked again if the layout went on without them, because then the answer says why.
		list: mods ?? (await show(api.GET('/api/v1/servers/{id}/mods', path)))
	};
};
