import { api, show } from '#lib/api/client.ts';
import type { PageLoad } from './$types';

export const load: PageLoad = async ({ parent, depends }) => {
	depends('app:friends');
	const { me } = await parent();
	const [friends, people] = await Promise.all([
		show(api.GET('/api/v1/friends')),
		me.admin ? show(api.GET('/api/v1/access')) : undefined
	]);
	return { friends, people };
};
