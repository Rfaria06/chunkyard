import { t } from '#lib/i18n/index.ts';

const minute = 60_000;
const day = 24 * 60 * minute;

const clockFormat = new Intl.DateTimeFormat(t.locale, {
	hour: '2-digit',
	minute: '2-digit',
	hourCycle: 'h23'
});
const weekdayFormat = new Intl.DateTimeFormat(t.locale, { weekday: 'long' });
const dateFormat = new Intl.DateTimeFormat(t.locale, {
	weekday: 'long',
	day: 'numeric',
	month: 'long'
});
const oldDateFormat = new Intl.DateTimeFormat(t.locale, {
	day: 'numeric',
	month: 'long',
	year: 'numeric'
});

/** Moves on while a page is open, so that "2 min ago" does not stay there for an hour. */
let current = $state(Date.now());
setInterval(() => (current = Date.now()), minute / 4);

export const now = () => current;

/** How many midnights are between that time and now. Negative if it is still to come. */
function daysAgo(time: Date) {
	const midnight = (date: Date) => new Date(date).setHours(0, 0, 0, 0);
	// Rounded, because a day has 23 or 25 hours twice a year.
	return Math.round((midnight(new Date(current)) - midnight(time)) / day);
}

export const clock = (at: string) => clockFormat.format(new Date(at));

export const weekday = (at: string) => weekdayFormat.format(new Date(at));

export const isToday = (at: string) => daysAgo(new Date(at)) === 0;

/** The day for a heading, such as "Today" or "Sunday 20 December". */
export function dayOf(at: string) {
	const time = new Date(at);
	const days = daysAgo(time);
	if (days === 0) return t.time.today;
	if (days === 1) return t.time.yesterday;
	if (days === -1) return t.time.tomorrow;
	return Math.abs(days) < 180 ? dateFormat.format(time) : oldDateFormat.format(time);
}

/** The day inside a sentence, as short as it can be without being unclear. */
export function shortDay(at: string) {
	const days = daysAgo(new Date(at));
	if (Math.abs(days) <= 1) return dayOf(at).toLowerCase();
	return Math.abs(days) < 7 ? weekday(at) : dayOf(at);
}

/** Only the time if it is today, and otherwise the day as well. */
export const moment = (at: string) =>
	isToday(at) ? clock(at) : t.time.dayAndClock(shortDay(at), clock(at));

/** How long ago something was, as a number and its unit. */
export function ago(at: string) {
	const minutes = Math.max(0, Math.floor((current - new Date(at).getTime()) / minute));
	if (minutes < 1) return { value: t.time.justNow };
	if (minutes < 60) return { value: String(minutes), unit: t.time.minutesAgo };
	const hours = Math.floor(minutes / 60);
	if (hours < 48) return { value: String(hours), unit: t.time.hoursAgo(hours) };
	return { value: String(Math.floor(hours / 24)), unit: t.time.daysAgo };
}

export function lasted(from: string, to: string) {
	const seconds = Math.round((new Date(to).getTime() - new Date(from).getTime()) / 1000);
	if (seconds < 1) return t.time.underASecond;
	return seconds < 90 ? t.time.seconds(seconds) : t.time.minutes(Math.round(seconds / 60));
}
