import { api, show } from '#lib/api/client.ts';
import type { PageLoad } from './$types';

export const load: PageLoad = async ({ params, depends }) => {
	depends('app:settings');
	const path = { params: { path: { id: params.id } } };
	const [settings, changes] = await Promise.all([
		show(api.GET('/api/v1/servers/{id}/settings', path)),
		show(api.GET('/api/v1/servers/{id}/settings/changes', path))
	]);
	return { settings, changes };
};
