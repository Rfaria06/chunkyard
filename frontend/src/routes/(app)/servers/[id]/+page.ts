import { api } from '#lib/api/client.ts';
import type { PageLoad } from './$types';

/** The overview is worth showing without backups, for example while the disk they are on is unplugged. */
export const load: PageLoad = async ({ params, depends }) => {
	depends('app:backups');
	const path = { params: { path: { id: params.id } } };
	const { data } = await api.GET('/api/v1/servers/{id}/backups', path);
	return { backups: data };
};
