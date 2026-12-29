import { api, show } from '#lib/api/client.ts';
import type { PageLoad } from './$types';

export const load: PageLoad = async ({ params, depends }) => {
	depends('app:backups', 'app:worlds');
	const [backups, worlds, jobs, settings] = await Promise.all([
		show(api.GET('/api/v1/servers/{id}/backups', { params: { path: { id: params.id } } })),
		show(api.GET('/api/v1/servers/{id}/worlds', { params: { path: { id: params.id } } })),
		show(api.GET('/api/v1/jobs')),
		show(api.GET('/api/v1/backup-settings'))
	]);
	return {
		backups,
		worlds,
		lastJob: jobs.find((job) => job.server === params.id && job.end),
		hours: settings.hours
	};
};
