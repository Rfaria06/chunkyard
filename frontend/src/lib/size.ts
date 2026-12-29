import { t } from '#lib/i18n/index.ts';

const units = ['bytes', 'KB', 'MB', 'GB', 'TB'];

/** The way most people read it: two digits are enough, and small numbers get one after the point. */
export function sizeOf(bytes: number) {
	let value = bytes;
	let unit = 0;
	while (value >= 1000 && unit < units.length - 1) {
		value /= 1000;
		unit++;
	}
	const digits = value < 10 && unit > 1 ? 1 : 0;
	return `${value.toLocaleString(t.locale, { maximumFractionDigits: digits })} ${units[unit]}`;
}
