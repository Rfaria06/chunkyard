import { api, show } from '#lib/api/client.ts';
import type { PageLoad } from './$types';

export const load: PageLoad = async ({ params, depends }) => {
	depends('app:backups');
	const [backups, jobs, settings] = await Promise.all([
		show(api.GET('/api/v1/servers/{id}/backups', { params: { path: { id: params.id } } })),
		show(api.GET('/api/v1/jobs')),
		show(api.GET('/api/v1/backup-settings'))
	]);
	return {
		backups,
		lastJob: jobs.find((job) => job.server === params.id && job.end),
		hours: settings.hours
	};
};
