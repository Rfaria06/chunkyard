import type { Job, ScheduledTask } from '#lib/api/client.ts';
import { t } from '#lib/i18n/index.ts';
import { live } from '#lib/live.svelte.ts';
import { sizeOf } from '#lib/size.ts';
import { clock, moment, now, shortDay, weekday } from '#lib/time.svelte.ts';

const hour = 3_600_000;

export const serverOf = (id: string | undefined) => live.servers.find((server) => server.id === id);

export const targetOf = (work: { server?: string }) =>
	work.server ? (serverOf(work.server)?.name ?? t.tasks.aServer) : t.tasks.allServers;

/** The times come from the next run, so that they are right in the time zone of whoever looks at them. */
export function rhythmOf(task: ScheduledTask) {
	if (task.rhythm === 'ALL_DAY') return t.tasks.allDay(task.hours ?? 0);
	if (task.rhythm === 'WHILE_PLAYED' || !task.next)
		return t.tasks.everyWhilePlayed(task.hours ?? 0);
	return task.rhythm === 'DAILY'
		? t.tasks.daily(clock(task.next))
		: t.tasks.weekly(weekday(task.next), clock(task.next));
}

export function nextOf(task: ScheduledTask) {
	if (!task.next) return t.tasks.whenPlayed;
	if (new Date(task.next).getTime() <= now()) return t.tasks.now;
	const next = moment(task.next);
	return next.charAt(0).toUpperCase() + next.slice(1);
}

/** Why a backup was not made although it was time for one. */
export function skippedOf(task: ScheduledTask) {
	const lastPlayed = serverOf(task.server)?.lastPlayed;
	const since = task.last && new Date(task.last.startedAt).getTime();
	const skipped =
		task.rhythm === 'WHILE_PLAYED' &&
		!task.next &&
		lastPlayed &&
		since &&
		now() > since + (task.hours ?? 0) * hour;
	return skipped ? t.tasks.notPlayedSince(shortDay(lastPlayed)) : undefined;
}

export function resultOf(job: Job) {
	const end = job.end;
	if (!end || end.outcome === 'STOPPED') return t.tasks.stopped;
	if (end.damaged) return t.tasks.someDamaged(end.damaged, end.backups);
	if (end.outcome === 'FAILED') return t.tasks.failed;
	switch (job.kind) {
		case 'CLEAN_UP':
			return end.bytes ? t.tasks.freed(sizeOf(end.bytes)) : t.tasks.nothingToFree;
		case 'CHECK':
			return t.tasks.allFine(end.backups);
		case 'LOOK_FOR_UPDATES':
			return t.tasks.found(end.updates);
		case 'LOOK_FOR_VERSIONS':
			return t.tasks.foundVersions(end.updates);
		default:
			return t.tasks.done;
	}
}

/** One line about something that is over. */
export function storyOf(job: Job) {
	const end = job.end;
	const words = t.tasks.history;
	if (!end || end.outcome === 'STOPPED')
		return words.stopped(t.tasks.names[job.kind], targetOf(job));
	if (end.damaged) return words.damaged(end.damaged, end.backups);
	if (end.outcome === 'FAILED') return words.failed(t.tasks.names[job.kind], targetOf(job));
	switch (job.kind) {
		case 'BACK_UP':
			return end.newBytes
				? words.backUp(targetOf(job), sizeOf(end.bytes), sizeOf(end.newBytes))
				: words.backUpSame(targetOf(job));
		case 'GO_BACK':
			return words.goBack(targetOf(job), job.startedBy ?? t.app);
		case 'DELETE_WORLD':
			return words.deleteWorld(targetOf(job), job.startedBy ?? t.app);
		case 'ARCHIVE':
			return words.archive(targetOf(job), job.startedBy ?? t.app);
		case 'BRING_BACK':
			return words.bringBack(targetOf(job), job.startedBy ?? t.app);
		case 'DELETE_SERVER':
			return words.deleteServer(job.startedBy ?? t.app);
		case 'LOOK_FOR_UPDATES':
			return words.lookedForUpdates(targetOf(job), end.updates);
		case 'LOOK_FOR_VERSIONS':
			return words.lookedForVersions(end.updates);
		case 'CLEAN_UP':
			return end.backups || end.bytes
				? words.cleanUp(end.backups, sizeOf(end.bytes))
				: words.nothingToCleanUp;
		case 'CHECK':
			return words.check(end.backups);
	}
}
