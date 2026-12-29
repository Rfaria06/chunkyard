import { t } from '#lib/i18n/index.ts';
import type { Me, Server } from '#lib/api/client.ts';
import type { IconName } from './Icon.svelte';

export type Destination = { href: string; name: string; icon: IconName };

export const pageOf = (server: Server) => `/servers/${server.id}`;

export function destinations(me: Me): Destination[] {
	const everyone: Destination[] = [
		{ href: '/', name: t.servers.page, icon: 'servers' },
		{ href: '/scheduled-tasks', name: t.tasks.page, icon: 'tasks' },
		{ href: '/friends', name: t.friends.page, icon: 'friends' },
		{ href: '/activity', name: t.activity.page, icon: 'activity' }
	];
	return me.admin
		? [...everyone, { href: '/settings', name: t.settings.page, icon: 'settings' }]
		: everyone;
}
