import type { Backup } from '#lib/api/client.ts';
import { t } from '#lib/i18n/index.ts';
import { moment } from '#lib/time.svelte.ts';

/** What makes somebody recognise the moment. */
export function describe(backup: Backup) {
	if (backup.name) return backup.name;
	switch (backup.reason) {
		case 'BEFORE_GOING_BACK':
			return t.world.beforeGoingBack(moment(backup.wentTo ?? backup.at));
		case 'BEFORE_DELETING_WORLD':
			return t.world.beforeDeletingWorld;
		case 'BEFORE_CHANGING_MODS':
			return t.world.beforeChangingMods;
		case 'BEFORE_UPGRADE':
			return t.world.beforeUpgrade(backup.version);
		case 'BEFORE_MODPACK_UPDATE':
			return t.world.beforeModpackUpdate(backup.modpack);
		case 'BEFORE_ARCHIVING':
			return t.world.beforeArchiving;
		case 'ASKED':
			return t.world.asked(backup.madeBy ?? t.app);
		case 'PLAYED':
			return backup.playing ? t.world.playing(backup.playing) : t.world.played;
	}
}
