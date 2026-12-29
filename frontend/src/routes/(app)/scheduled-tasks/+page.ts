import { api, show } from '#lib/api/client.ts';
import type { PageLoad } from './$types';

export const load: PageLoad = async ({ depends }) => {
	depends('app:jobs');
	return { jobs: await show(api.GET('/api/v1/jobs')) };
};
