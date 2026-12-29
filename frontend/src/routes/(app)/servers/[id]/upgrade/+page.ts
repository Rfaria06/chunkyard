import { redirect } from '@sveltejs/kit';
import { api, show } from '#lib/api/client.ts';
import type { PageLoad } from './$types';

/** The best newer version, unless somebody chose another one. */
export const load: PageLoad = async ({ params, url, depends }) => {
	depends('app:upgrades');
	const path = { id: params.id };
	const modpack = await api.GET('/api/v1/servers/{id}/modpack', { params: { path } });
	if (modpack.data) {
		// It decides about Minecraft, and has its place there.
		redirect(307, `/servers/${params.id}/mods`);
	}
	const upgrades = await show(api.GET('/api/v1/servers/{id}/upgrades', { params: { path } }));
	const version = [url.searchParams.get('version'), upgrades.next?.version].find(
		(wish) => wish && upgrades.newer.includes(wish)
	);
	const chosen = version ?? upgrades.newer[0];
	const check =
		chosen &&
		(await show(
			api.GET('/api/v1/servers/{id}/upgrades/{version}', {
				params: { path: { ...path, version: chosen } }
			})
		));
	return { upgrades, check: check || undefined };
};
