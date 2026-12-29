import { api } from '#lib/api/client.ts';
import type { PageLoad } from './$types';

/** The overview is worth showing without these, for example while the disk with the backups is unplugged. */
export const load: PageLoad = async ({ params, depends }) => {
	depends('app:backups', 'app:upgrades');
	const path = { params: { path: { id: params.id } } };
	const [backups, upgrades, modpack] = await Promise.all([
		api.GET('/api/v1/servers/{id}/backups', path),
		api.GET('/api/v1/servers/{id}/upgrades', path),
		api.GET('/api/v1/servers/{id}/modpack', path)
	]);
	return { backups: backups.data, upgrades: upgrades.data, modpack: modpack.data };
};
