import { api, show } from '#lib/api/client.ts';
import type { LayoutLoad } from './$types';

export const load: LayoutLoad = async () => {
	const me = await show(api.GET('/api/v1/me'));
	return { me, servers: await show(api.GET('/api/v1/servers')) };
};
