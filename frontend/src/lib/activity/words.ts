import type { Activity, Setting } from '#lib/api/client.ts';
import { t } from '#lib/i18n/index.ts';
import { say, all as settings } from '#lib/settings/words.ts';
import { serverOf } from '#lib/tasks/words.ts';
import { moment } from '#lib/time.svelte.ts';
import { nameOf } from '#lib/worlds/worlds.ts';

const words = t.activity.did;

/** What happened without anybody doing it. Empty for everything else, which has a story with a person in it. */
export function eventOf({ what, after }: Activity) {
	switch (what) {
		case 'FAILED':
			return t.activity.happened.failed;
		case 'CHANGE_TAKEN_BACK':
			return t.activity.happened.takenBack;
		case 'BACKUP_FAILED':
			return t.activity.happened.backupFailed;
		case 'BACKUPS_DAMAGED':
			return t.activity.happened.damaged(Number(after));
	}
}

/** What stands behind the name of whoever did it. */
export function storyOf({ what, about, before, after, server }: Activity) {
	const mods = t.mods.words[serverOf(server)?.kind ?? 'FABRIC'];
	const world = nameOf(about || undefined);
	switch (what) {
		case 'COMMAND_TYPED':
			return words.typed(about);
		case 'SETTING_CHANGED': {
			const name = about as Setting['name'];
			return ['true', 'false'].includes(after)
				? words.turned(settings[name].name, after === 'true')
				: words.setting(settings[name].name, say(name, before), say(name, after));
		}
		case 'WORLD_CREATED':
			return words.worldCreated(world);
		case 'WORLD_UPLOADED':
			return words.worldUploaded(world);
		case 'WORLD_RENAMED':
			return words.worldRenamed(nameOf(before || undefined), after);
		case 'WORLD_USED':
			return words.worldUsed(world);
		case 'WORLD_DELETED':
			return words.worldDeleted(world);
		case 'MOD_ADDED':
			return words.modAdded(mods[0], about);
		case 'MOD_UPDATED':
			return words.modUpdated((t.mods.software as Record<string, string>)[about] ?? about);
		case 'MODS_UPDATED':
			return words.modsUpdated(mods[1]);
		case 'MOD_REMOVED':
			return words.modRemoved(mods[0], about);
		case 'MOD_TURNED_ON':
			return words.turned(about, true);
		case 'MOD_TURNED_OFF':
			return words.turned(about, false);
		case 'UPGRADED':
			return words.upgraded(before, after);
		case 'MODPACK_UPDATED':
			return words.modpackUpdated(about, before, after);
		case 'FILE_CHANGED':
			return words.fileChanged(about);
		case 'FILE_UPLOADED':
			return words.fileUploaded(about);
		case 'FILE_DELETED':
			return words.fileDeleted(about);
		case 'HELPER_ADDED':
			return words.helperAdded(about);
		case 'HELPER_REMOVED':
			return words.helperRemoved(about);
		case 'SOURCE_CONNECTED':
			return words.connected(t.modpacks.sources[about as 'CURSEFORGE']);
		case 'SOURCE_DISCONNECTED':
			return words.disconnected(t.modpacks.sources[about as 'CURSEFORGE']);
		case 'PLAYER_ADDED':
			return words.playerAdded(about);
		case 'PLAYER_REMOVED':
			return words.playerRemoved(about);
		case 'ROLE_CHANGED':
			return words.role[after as keyof typeof words.role](about);
		case 'KICKED':
			return words.kicked(about);
		case 'BANNED':
			return words.banned(about);
		case 'BAN_ENDED':
			return words.banEnded(about);
		case 'WENT_BACK':
			return words.wentBack(moment(after));
		case 'BACKUP_NAMED':
			return after ? words.backupNamed(moment(about), after) : words.backupUnnamed(moment(about));
		case 'BACKUP_DELETED':
			return words.backupDeleted(moment(about));
		case 'BACKUPS_CLEANED_UP':
			return words.cleanedUp(Number(after));
		case 'BACKUP_HOURS_CHANGED':
			return words.hours(Number(after));
		case 'BACKUP_KEEPING_CHANGED':
			return words.keeping(t.settings.keeping[after as keyof typeof t.settings.keeping]);
		default:
			return words.simple[what as keyof typeof words.simple];
	}
}
