import { api, show } from '#lib/api/client.ts';
import type { PageLoad } from './$types';

export const load: PageLoad = async () => ({
	people: await show(api.GET('/api/v1/activity/people'))
});
