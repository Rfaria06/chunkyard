import { api, show } from '#lib/api/client.ts';
import type { PageLoad } from './$types';

export const load: PageLoad = async () => ({
	installation: await show(api.GET('/api/v1/installation'))
});
