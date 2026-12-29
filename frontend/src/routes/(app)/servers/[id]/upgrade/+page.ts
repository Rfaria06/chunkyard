import { api, show } from '#lib/api/client.ts';
import type { PageLoad } from './$types';

/** The best newer version, unless somebody chose another one. */
export const load: PageLoad = async ({ params, url, depends }) => {
	depends('app:upgrades');
	const path = { id: params.id };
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
