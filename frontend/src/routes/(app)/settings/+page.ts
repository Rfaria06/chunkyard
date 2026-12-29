import { api, show } from '#lib/api/client.ts';
import type { PageLoad } from './$types';

export const load: PageLoad = async () => {
	const [installation, backups, sources] = await Promise.all([
		show(api.GET('/api/v1/installation')),
		show(api.GET('/api/v1/backup-settings')),
		show(api.GET('/api/v1/mod-sources'))
	]);
	return { installation, backups, sources };
};
