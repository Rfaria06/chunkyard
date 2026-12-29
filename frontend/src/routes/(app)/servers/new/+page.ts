import { api, show, type Source } from '#lib/api/client.ts';
import type { PageLoad } from './$types';

/** Somebody who has picked a modpack comes here with `?modpack=MODRINTH:its-id`. */
export const load: PageLoad = async ({ url }) => {
	const [source, project] = (url.searchParams.get('modpack') ?? '').split(/:(.*)/s);
	const path = { source: source as Source, project: project ?? '' };
	const [options, modpack] = await Promise.all([
		show(api.GET('/api/v1/servers/options')),
		project
			? show(api.GET('/api/v1/catalog/modpacks/{source}/{project}', { params: { path } }))
			: undefined
	]);
	return { options, modpack };
};
